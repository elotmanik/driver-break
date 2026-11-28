package com.elotmanik.driverbreak.driver

import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The search service's foreground type while the app is hidden (#89).
 *
 * The microphone type is set only when RECORD_AUDIO is granted. Without it the
 * service stays location only, and the bubble's ✗ still silences the offer.
 * Revoking a granted runtime permission kills the process, so the refusal case
 * runs first and is skipped when an earlier class already granted the permission:
 * it would otherwise pass while checking the granted type. This does not speak
 * "oui" or "non". A spoken answer while the app is hidden, on a real phone, is
 * pending and not done. Under instrumentation a recording can start with Home
 * in front even without the microphone type, so a missing silencing line is not a check.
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
        assumeFalse(
            "RECORD_AUDIO is already granted, so this run cannot show a location-only service",
            recordAudioGranted(),
        )
        val viewModel = startSearch(microphoneGranted = false)
        onMain { viewModel.onLookingForFood() }
        check(viewModel.uiState.value is DriverHomeUiState.AskingPermission) {
            "The microphone was not asked: ${viewModel.uiState.value}"
        }
        // The dialog asked for the microphone only. Refusing it still starts the search.
        onMain { viewModel.onPermissionResult(granted = false) }

        waitUntil("the search service to start without requiring the microphone") {
            SearchServiceProbe.serviceRunning()
        }
        assertServiceTypeMatches(recordAudioGranted = false)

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
    fun microphoneGrantedSetsTheMicrophoneTypeWhileTheAppIsHidden() {
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
        assertTrue(recordAudioGranted())
        val viewModel = startSearch(microphoneGranted = true)
        onMain { viewModel.onLookingForFood() }

        waitUntil("the search service to start with the microphone type") {
            SearchServiceProbe.serviceRunning()
        }

        device.pressHome()
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        assertTrue("The app stayed in front on API ${Build.VERSION.SDK_INT}", left)
        assertTrue("The search stopped when the app hid", SearchServiceProbe.serviceRunning())
        assertServiceTypeMatches(recordAudioGranted = true)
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

    private fun recordAudioGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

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
    }
}
