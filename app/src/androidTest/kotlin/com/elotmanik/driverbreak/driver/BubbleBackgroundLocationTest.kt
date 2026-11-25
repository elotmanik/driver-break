package com.elotmanik.driverbreak.driver

import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.core.geo.Geo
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Foreground location while Waze, Maps or Home is in front, with the bubble up.
 * The fused provider is the real one. A fake tracker would not show whether
 * Android still delivers fixes once this app's activity is gone.
 */
@RunWith(AndroidJUnit4::class)
class BubbleBackgroundLocationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = context.packageName
    private val mockLocation = MockLocation()
    private val store = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val partners = SwitchingPartnerSearch()

    private var screen: Job? = null

    @Before
    fun allowOverlayAndMockLocation() {
        SystemDialogs.dismissNotResponding(device)
        OverlayPermissionShell.setAllowed(true)
        mockLocation.start()
    }

    @After
    fun stopTheSearch() {
        screen?.cancel()
        store.clear()
        scope.cancel()
        mockLocation.stop()
        OverlayPermissionShell.setAllowed(false)
    }

    @Test
    fun aNewFixUpdatesTheBubbleWhileAnotherAppIsInFront() {
        val container = (context.applicationContext as DriverBreakApplication).container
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
                        // As in the app: since #30 the location service, not the bubble's, keeps the fixes coming.
                        searchForeground = container.searchLocation,
                    ) as T
                }
            },
        )[DriverHomeViewModel::class.java]
        // The screen is watching, which is how the driver starts the search.
        screen = scope.launch { viewModel.uiState.collect {} }
        waitForMain()
        viewModel.onLookingForFood()

        partners.name = "Chez Marco"
        // The screen shows the offer, so the bubble has it without drawing its details (#76).
        waitForFix(LATITUDE, LONGITUDE, "the bubble's partner", "Chez Marco") {
            container.bubbleSession.model.value.partner?.name
        }
        device.waitForIdle()
        assertNull(device.findObject(By.res(pkg, "bubble_details")))

        // Leaving the driver home drops the only screen subscriber. Tracking
        // continues because the search's location service is still running.
        screen?.cancel()
        screen = null
        waitForMain()
        val coveredBy = openNavigationAppOrHome()

        val moved = Geo.offset(LATITUDE, LONGITUDE, northMeters = 200.0, eastMeters = 0.0)
        partners.name = "Leo"
        waitForDetails(moved.first, moved.second, "Leo")
        assertNotEquals(pkg, device.currentPackageName)
        check(coveredBy.isNotEmpty())
    }

    private fun waitForDetails(latitude: Double, longitude: Double, name: String) =
        waitForFix(latitude, longitude, "bubble details", name) {
            device.findObject(By.res(pkg, "bubble_details"))?.text
        }

    private fun waitForFix(latitude: Double, longitude: Double, what: String, name: String, read: () -> String?) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        var last = ""
        var nextSendAt = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            // Fused location keeps fixes at least its 10s request interval apart.
            // Sending on every poll makes each new mock "too fast", so a fix that
            // landed before the listener existed is never replaced.
            if (now >= nextSendAt) {
                mockLocation.send(latitude, longitude, speedMetersPerSecond = 0f)
                nextSendAt = now + LOCATION_SEND_GAP_MILLIS
            }
            last = read().orEmpty()
            if (last.contains(name)) return
            SystemClock.sleep(POLL_MILLIS)
        }
        error(
            "On API ${Build.VERSION.SDK_INT}, $what were '$last' while " +
                "${device.currentPackageName} was in front, expected $name",
        )
    }

    private fun openNavigationAppOrHome(): String {
        for (packageName in listOf("com.waze", "com.google.android.apps.maps")) {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: continue
            SystemDialogs.grantFirstLaunchPermissions(packageName)
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val opened = device.wait({ it.currentPackageName == packageName }, TIMEOUT_MILLIS) == true
            if (opened) return packageName
        }
        device.pressHome()
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        check(left) { "Home did not cover $pkg (still ${device.currentPackageName})" }
        return device.currentPackageName
    }

    private fun waitForMain() {
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { latch.countDown() }
        check(latch.await(5, TimeUnit.SECONDS)) { "The main thread did not run" }
    }

    private class SwitchingPartnerSearch : PartnerSearchRepository {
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
