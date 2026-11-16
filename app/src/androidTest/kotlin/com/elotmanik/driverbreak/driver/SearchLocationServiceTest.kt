package com.elotmanik.driverbreak.driver

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.driver.location.SearchLocationService
import com.elotmanik.driverbreak.driver.location.SearchNotification
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.SystemDialogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The search with Waze, Google Maps or Home in front, and no bubble (#30).
 *
 * The app only holds "while in use" location. Without the location foreground
 * service, the fused provider gives no positions once nothing of the app is on
 * screen (seen on API 34 while fixing #26). The tracker and the service are the
 * real ones: a fake would not show whether Android still delivers fixes.
 */
@RunWith(AndroidJUnit4::class)
class SearchLocationServiceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = context.packageName
    private val container = (context.applicationContext as DriverBreakApplication).container
    private val mockLocation = MockLocation()
    private val store = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val partners = NamedPartnerSearch()

    private var screen: Job? = null
    private var foreground: ActivityScenario<ComponentActivity>? = null

    @Before
    fun denyTheBubbleAndMockLocation() {
        SystemDialogs.dismissNotResponding(device)
        // No overlay: only the location service can keep the search running.
        OverlayPermissionShell.setAllowed(false)
        mockLocation.start()
        // The driver activates the search on screen, as in the app.
        foreground = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun endTheSearch() {
        screen?.cancel()
        store.clear()
        scope.cancel()
        // Clearing the ViewModel ends the search, so the service must go too.
        waitUntil("the location service to stop after the test") { !serviceRunning() }
        foreground?.close()
        mockLocation.stop()
        device.pressHome()
    }

    @Test
    fun theSearchKeepsReceivingPositionsWithAnotherAppInFrontUntilItIsStopped() {
        assertFalse("the service ran before activation", serviceRunning())
        val viewModel = startSearch()

        waitForPartner(viewModel, LATITUDE, LONGITUDE, "Chez Marco")
        assertServiceWithNotification()

        val coveredBy = leaveTheApp()
        val moved = Geo.offset(LATITUDE, LONGITUDE, northMeters = 200.0, eastMeters = 0.0)
        partners.name = "Leo"
        waitForPartner(viewModel, moved.first, moved.second, "Leo")
        assertNotEquals(pkg, device.currentPackageName)
        assertServiceWithNotification()

        onMain { viewModel.onStopSearch() }

        waitUntil("the location service to stop with $coveredBy in front") { !serviceRunning() }
        waitUntil("the search notification to be removed") { !notificationShown() }
        assertEquals(DriverHomeUiState.Idle(), viewModel.uiState.value)
    }

    @Test
    fun turningLocationOffWithAnotherAppInFrontEndsTheSearchAndStopsTheService() {
        val viewModel = startSearch()
        waitForPartner(viewModel, LATITUDE, LONGITUDE, "Chez Marco")
        leaveTheApp()

        mockLocation.setLocationEnabled(false, appInFront = false)

        waitUntil("the search to end on location off") {
            viewModel.uiState.value == DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable)
        }
        waitUntil("the location service to stop") { !serviceRunning() }
        waitUntil("the search notification to be removed") { !notificationShown() }
    }

    private fun startSearch(): DriverHomeViewModel {
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return DriverHomeViewModel(
                        FusedLocationTracker(context),
                        partners,
                        FakeVoiceInput(microphoneGranted = true),
                        container.overlayPermission,
                        container.bubbleOverlay,
                        searchForeground = container.searchLocation,
                    ) as T
                }
            },
        )[DriverHomeViewModel::class.java]
        // The driver home is watching while the driver taps "Je cherche à manger".
        screen = scope.launch { viewModel.uiState.collect {} }
        waitForMain()
        onMain { viewModel.onLookingForFood() }
        waitUntil("the location service to start on activation") { serviceRunning() }
        return viewModel
    }

    /** Leaves the driver home: its screen stops watching and another app comes in front. */
    private fun leaveTheApp(): String {
        screen?.cancel()
        screen = null
        waitForMain()
        for (packageName in listOf("com.waze", "com.google.android.apps.maps")) {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: continue
            SystemDialogs.grantFirstLaunchPermissions(packageName)
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (device.wait({ it.currentPackageName == packageName }, TIMEOUT_MILLIS) == true) return packageName
        }
        device.pressHome()
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        check(left) { "Home did not cover $pkg (still ${device.currentPackageName})" }
        return device.currentPackageName
    }

    private fun waitForPartner(viewModel: DriverHomeViewModel, latitude: Double, longitude: Double, name: String) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        var nextSendAt = 0L
        var last: DriverHomeUiState = viewModel.uiState.value
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            // Fused location keeps fixes at least its 10s request interval apart.
            if (now >= nextSendAt) {
                mockLocation.send(latitude, longitude, speedMetersPerSecond = 0f)
                nextSendAt = now + LOCATION_SEND_GAP_MILLIS
            }
            last = viewModel.uiState.value
            val phase = (last as? DriverHomeUiState.Searching)?.phase as? SearchPhase.PartnerFound
            if (phase?.partner?.name == name) return
            SystemClock.sleep(POLL_MILLIS)
        }
        error(
            "On API ${Build.VERSION.SDK_INT}, the search was $last while " +
                "${device.currentPackageName} was in front, expected $name",
        )
    }

    private fun assertServiceWithNotification() {
        check(serviceRunning()) { "The location service is not in the foreground" }
        // From API 33 the notification only shows once the driver allows notifications.
        // Android then still lists the service in the task manager.
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            check(notificationShown()) { "The search notification is missing" }
        }
    }

    @Suppress("DEPRECATION")
    private fun serviceRunning(): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        // getRunningServices still returns the caller's own services.
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == SearchLocationService::class.java.name && it.foreground
        }
    }

    private fun notificationShown(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.activeNotifications.any { it.id == SearchNotification.ID }
    }

    private fun waitUntil(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(POLL_MILLIS)
        }
        check(condition()) { "Timed out waiting for $description on API ${Build.VERSION.SDK_INT}" }
    }

    private fun onMain(action: () -> Unit) {
        instrumentation.runOnMainSync(action)
    }

    private fun waitForMain() {
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { latch.countDown() }
        check(latch.await(5, TimeUnit.SECONDS)) { "The main thread did not run" }
    }

    private class NamedPartnerSearch : PartnerSearchRepository {
        @Volatile
        var name: String = "Chez Marco"

        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(
                PartnerMatch(
                    id = name,
                    name = name,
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
        const val TIMEOUT_MILLIS = 20_000L
        const val POLL_MILLIS = 400L

        /** Past the fused location request interval of 10 seconds. */
        const val LOCATION_SEND_GAP_MILLIS = 11_000L
    }
}
