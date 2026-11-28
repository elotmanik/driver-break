package com.elotmanik.driverbreak.driver

import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.bubble.OfferAnswer
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.NotificationPermission
import com.elotmanik.driverbreak.driver.location.searchForegroundServiceType
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.SearchServiceProbe
import com.elotmanik.driverbreak.testing.SystemDialogs
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A spoken "oui" or "non" while the app is hidden (#89).
 *
 * The search service is type microphone only when RECORD_AUDIO is granted, and
 * that type is what stops Android from silencing the recording. Revoking a
 * granted runtime permission kills the process, so the test that needs the
 * permission missing runs first and is only meaningful while nothing earlier
 * in the run has granted it. The granted test grants it itself.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BackgroundMicrophoneTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = context.packageName
    private val container = (context.applicationContext as DriverBreakApplication).container
    private val store = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tracker = PushedLocationTracker()

    private var screen: Job? = null
    private var foreground: ActivityScenario<ComponentActivity>? = null

    @Before
    fun prepare() {
        SystemDialogs.dismissNotResponding(device)
        grantRuntimePermission(Manifest.permission.ACCESS_FINE_LOCATION)
        grantRuntimePermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        // The service's location type needs the permission on API 34. Notifications
        // are not part of this check.
        OverlayPermissionShell.setAllowed(true)
        foreground = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun stopTheSearch() {
        screen?.cancel()
        scope.cancel()
        instrumentation.runOnMainSync { store.clear() }
        waitUntil("the search service to stop") { !SearchServiceProbe.serviceRunning() }
        foreground?.close()
        OverlayPermissionShell.setAllowed(false)
        device.pressHome()
    }

    @Test
    fun microphoneDeniedKeepsTheSearchOnLocationAndTheBubbleDeclineWorks() {
        val grantedAtStart = recordAudioGranted()
        val viewModel = startSearch(microphoneGranted = false)
        // The dialog asked for the microphone only. Refusing it still starts the search.
        onMain { viewModel.onPermissionResult(granted = false) }

        waitUntil("the search service to start without requiring the microphone") {
            SearchServiceProbe.serviceRunning()
        }
        assertServiceTypeMatches(grantedAtStart)

        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitUntil("a partner to be offered") {
            (viewModel.uiState.value as? DriverHomeUiState.Searching)?.phase is SearchPhase.PartnerFound
        }
        // The bubble is what the driver uses once the app has hidden (#78). A click
        // while this activity is still in front can miss the overlay on API 37.
        device.pressHome()
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        assertTrue("The app stayed in front on API ${Build.VERSION.SDK_INT}", left)
        val decline = device.wait(Until.findObject(By.res(pkg, "bubble_decline")), TIMEOUT_MILLIS)
        assertNotNull(
            "The bubble's ✗ is missing without the microphone: ${viewModel.uiState.value}, " +
                "bubble ${container.bubbleSession.model.value}",
            decline,
        )
        decline.click()

        waitUntil("the bubble's ✗ to silence the offer (${viewModel.uiState.value})") {
            val phase = (viewModel.uiState.value as? DriverHomeUiState.Searching)?.phase
            phase is SearchPhase.PartnerFound && phase.offer == null
        }
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_decline")), TIMEOUT_MILLIS))
        assertEquals(OfferAnswer.Declined, container.bubbleSession.model.value.answer)
        assertTrue(SearchServiceProbe.serviceRunning())
    }

    @Test
    fun microphoneGrantedLetsAHiddenSearchRecord() {
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
        assertTrue(recordAudioGranted())
        val viewModel = startSearch(microphoneGranted = true)
        onMain { viewModel.onLookingForFood() }

        waitUntil("the search service to start with the microphone type") {
            SearchServiceProbe.serviceRunning()
        }
        assertServiceTypeMatches(recordAudioGranted = true)

        device.pressHome()
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        assertTrue("The app stayed in front on API ${Build.VERSION.SDK_INT}", left)
        assertTrue("The search stopped when the app hid", SearchServiceProbe.serviceRunning())

        shell("logcat -c")
        val recorder = startRecording()
        try {
            val silenced = waitForSilencingLog()
            assertNull(
                "Android silenced the microphone while the search service was in front: $silenced",
                silenced,
            )
            assertEquals(
                "The recording did not start while the app was hidden on API ${Build.VERSION.SDK_INT}",
                AudioRecord.RECORDSTATE_RECORDING,
                recorder.recordingState,
            )
        } finally {
            recorder.release()
        }
        assertTrue(viewModel.uiState.value is DriverHomeUiState.Searching)
    }

    private fun startSearch(microphoneGranted: Boolean): DriverHomeViewModel {
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return DriverHomeViewModel(
                        tracker,
                        OnePartner(),
                        FakeVoiceInput(microphoneGranted = microphoneGranted),
                        container.overlayPermission,
                        container.bubbleOverlay,
                        searchForeground = container.searchLocation,
                        notificationPermission = NotificationPermission.NOT_NEEDED,
                    ) as T
                }
            },
        )[DriverHomeViewModel::class.java]
        // The driver home is watching, which is how the driver starts the search.
        screen = scope.launch { viewModel.uiState.collect {} }
        waitForMain()
        if (microphoneGranted) return viewModel
        onMain { viewModel.onLookingForFood() }
        check(viewModel.uiState.value is DriverHomeUiState.AskingPermission) {
            "The microphone was not asked: ${viewModel.uiState.value}"
        }
        return viewModel
    }

    private fun assertServiceTypeMatches(recordAudioGranted: Boolean) {
        val actual = SearchServiceProbe.foregroundServiceType()
        val expected = searchForegroundServiceType(Build.VERSION.SDK_INT, recordAudioGranted)
        assertEquals(expected, actual)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val microphone = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (recordAudioGranted) {
                assertTrue(actual != null && actual and microphone != 0)
            } else {
                assertTrue(actual != null && actual and microphone == 0)
            }
        }
    }

    private fun startRecording(): AudioRecord {
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        check(min > 0) { "This emulator has no buffer size for a recording ($min)" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            min,
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            "The recording did not initialize on API ${Build.VERSION.SDK_INT}"
        }
        recorder.startRecording()
        return recorder
    }

    /** The audioserver line from the issue, or null if it never arrives. */
    private fun waitForSilencingLog(): String? {
        val deadline = SystemClock.uptimeMillis() + SILENCE_WINDOW_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            val line = shell("logcat -d -t 80").lineSequence().firstOrNull { logged ->
                "silencing record" in logged && pkg in logged
            }
            if (line != null) return line
            SystemClock.sleep(POLL_MILLIS)
        }
        return null
    }

    private fun recordAudioGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command),
    ).use { it.readBytes().decodeToString() }

    private fun onMain(action: () -> Unit) {
        instrumentation.runOnMainSync(action)
    }

    private fun waitForMain() {
        val ran = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { ran.countDown() }
        check(ran.await(5, TimeUnit.SECONDS)) { "The main thread did not run" }
    }

    private fun waitUntil(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(POLL_MILLIS)
        }
        check(condition()) { "Timed out waiting for $description on API ${Build.VERSION.SDK_INT}" }
    }

    private class PushedLocationTracker : LocationTracker {
        private val updates = MutableSharedFlow<LocationUpdate>(replay = 1)

        override fun hasPermission(): Boolean = true

        override fun updates(): Flow<LocationUpdate> = updates

        fun send(update: LocationUpdate) {
            updates.tryEmit(update)
        }
    }

    private class OnePartner : PartnerSearchRepository {
        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(
                PartnerMatch(
                    id = "marco",
                    name = "Chez Marco",
                    distanceMeters = 300,
                    offerText = "café offert",
                    parkingInfo = "stationnement souvent disponible",
                    latitude = latitude,
                    longitude = longitude,
                ),
            )
    }

    private companion object {
        const val LATITUDE = 48.85
        const val LONGITUDE = 2.35
        const val TIMEOUT_MILLIS = 15_000L
        const val POLL_MILLIS = 200L

        /** Long enough for audioserver to log a silenced recording, short of a fixed sleep in the pass. */
        const val SILENCE_WINDOW_MILLIS = 3_000L
    }
}
