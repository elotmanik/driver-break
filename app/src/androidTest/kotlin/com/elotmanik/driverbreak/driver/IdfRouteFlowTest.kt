package com.elotmanik.driverbreak.driver

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.AndroidNotificationPermission
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.IdfFixtureSeed
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.RoutePoint
import com.elotmanik.driverbreak.testing.SearchServiceProbe
import com.elotmanik.driverbreak.testing.SystemDialogs
import com.elotmanik.driverbreak.testing.allowNotifications
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A few points of the Île-de-France routes (#71), replayed through the real fused
 * provider in mock mode, against the Firestore emulator seeded with the #69 merchants.
 *
 * The JVM test `IdfRouteReplayTest` covers every route point and the timings. This
 * one checks on a device that the seeded fixtures give the same partner, or none,
 * with the app on screen and with another app in front (#30).
 *
 * Only the merchants within [IdfFixtureSeed.SEED_MARGIN_METERS] of these points are
 * seeded, every status included: for these points that is the same as all 110, and
 * it keeps the self-hosted job short.
 */
@RunWith(AndroidJUnit4::class)
class IdfRouteFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val mockLocation by lazy { MockLocation() }
    private val fixtures get() = IdfFixtureSeed.fixtures
    private val ids = mutableListOf<String>()

    private val store = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var screen: Job? = null
    private var foreground: ActivityScenario<ComponentActivity>? = null

    private val arcueil get() = fixtures.route("south-to-north").point("arcueil")
    private val gentilly get() = fixtures.route("south-to-north").point("gentilly")
    private val maisonBlanche get() = fixtures.route("south-to-north").point("maison-blanche")
    private val alesia get() = fixtures.route("alesia-stop-and-jitter").point("center")
    private val offerOffAlone get() = fixtures.route("ineligible-merchants").point("offer-off-alone")

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        SystemDialogs.dismissNotResponding(device)
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
        ids += IdfFixtureSeed.seedAround(listOf(arcueil, gentilly, maisonBlanche, alesia, offerOffAlone))
        mockLocation.start()
        // No microphone or notification dialog over the app (#64).
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
        allowNotifications()
    }

    @After
    fun tearDown() {
        screen?.cancel()
        store.clear()
        scope.cancel()
        if (foreground != null) {
            // Clearing the ViewModel ends the search, so the service must go too.
            waitUntil("the location service to stop after the test") { !SearchServiceProbe.serviceRunning() }
            foreground?.close()
            device.pressHome()
        }
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            mockLocation.stop()
            ids.forEach(EmulatorFirestoreAdmin::deleteRestaurant)
        }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun aDriveOverTheFixturesShowsTheNearestPartnerInTheBandOrNone() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()

            // Arcueil: a partner 200 to 500 m away, with its offer and parking.
            val arcueilPartner = fixtures.restaurant(requireNotNull(arcueil.expectedPartner).id)
            driveOnScreen(arcueil)
            composeRule.onNodeWithTag(DriverHomeTestTags.PARTNER_FOUND)
                .assertTextContains("${arcueilPartner.name}, à ${arcueil.expectedPartner?.distanceMeters} mètres")
            composeRule.onNodeWithText(arcueilPartner.offerText, substring = true).assertExists()
            composeRule.onNodeWithText(arcueilPartner.parkingInfo, substring = true).assertExists()

            // Only a merchant with its offer off in the band: no partner.
            driveOnScreen(offerOffAlone)

            // Alésia, a dense cluster: closer merchants under 200 m and a pending one are not shown.
            driveOnScreen(alesia)
            for (id in listOf("fixture-idf-paris-01", "fixture-idf-paris-02", "fixture-idf-paris-03", "fixture-idf-paris-04")) {
                composeRule.onNodeWithText(fixtures.restaurant(id).name, substring = true).assertDoesNotExist()
            }
        }
    }

    @Test
    fun withAnotherAppInFrontTheDriveStillFindsThePartnerOfEachNewPoint() {
        // No bubble: only the location service keeps the search running (#30).
        OverlayPermissionShell.setAllowed(false)
        foreground = ActivityScenario.launch(ComponentActivity::class.java)
        val viewModel = startSearch()
        waitForPhase(viewModel, gentilly)
        check(SearchServiceProbe.serviceRunning()) { "The location service did not start" }

        val coveredBy = leaveTheApp()
        waitForPhase(viewModel, maisonBlanche)
        waitForPhase(viewModel, offerOffAlone)
        assertNotEquals(context.packageName, device.currentPackageName)
        check(SearchServiceProbe.serviceRunning()) { "The location service stopped with $coveredBy in front" }

        instrumentation.runOnMainSync { viewModel.onStopSearch() }
        waitUntil("the location service to stop") { !SearchServiceProbe.serviceRunning() }
        assertEquals(DriverHomeUiState.Idle(), viewModel.uiState.value)
    }

    /** Sends [point] until the driver home shows what the generator expects there. */
    private fun driveOnScreen(point: RoutePoint) {
        val expected = point.expectedPartner
        var nextSendAt = 0L
        composeRule.waitUntil(DRIVE_TIMEOUT_MILLIS) {
            val now = SystemClock.uptimeMillis()
            if (now >= nextSendAt) {
                mockLocation.send(point.latitude, point.longitude, point.speedMetersPerSecond)
                nextSendAt = now + LOCATION_SEND_GAP_MILLIS
            }
            if (composeRule.onAllNodes(hasTestTag(CommonTestTags.ERROR_MESSAGE)).fetchSemanticsNodes().isNotEmpty()) {
                throw AssertionError("The search ended with an error at ${point.label}")
            }
            if (expected == null) {
                composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.NO_PARTNER)).fetchSemanticsNodes().isNotEmpty()
            } else {
                val name = fixtures.restaurant(expected.id).name
                composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.PARTNER_FOUND) and hasText(name, substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun startSearch(): DriverHomeViewModel {
        val container = (context.applicationContext as DriverBreakApplication).container
        val viewModel = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return DriverHomeViewModel(
                        FusedLocationTracker(context),
                        container.partnerSearchRepository,
                        FakeVoiceInput(microphoneGranted = true),
                        container.overlayPermission,
                        container.bubbleOverlay,
                        searchForeground = container.searchLocation,
                        notificationPermission = AndroidNotificationPermission(context),
                    ) as T
                }
            },
        )[DriverHomeViewModel::class.java]
        // The driver home is watching while the driver taps "Je cherche à manger".
        screen = scope.launch { viewModel.uiState.collect {} }
        waitForMain()
        instrumentation.runOnMainSync { viewModel.onLookingForFood() }
        check(viewModel.uiState.value is DriverHomeUiState.Searching) {
            "The search did not start on activation: ${viewModel.uiState.value}"
        }
        waitUntil("the location service to start on activation") { SearchServiceProbe.serviceRunning() }
        return viewModel
    }

    /** Sends [point] until the search shows the partner the generator expects there, or none. */
    private fun waitForPhase(viewModel: DriverHomeViewModel, point: RoutePoint) {
        val expected = point.expectedPartner
        val deadline = SystemClock.uptimeMillis() + DRIVE_TIMEOUT_MILLIS
        var nextSendAt = 0L
        var last: DriverHomeUiState = viewModel.uiState.value
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            if (now >= nextSendAt) {
                mockLocation.send(point.latitude, point.longitude, point.speedMetersPerSecond)
                nextSendAt = now + LOCATION_SEND_GAP_MILLIS
            }
            last = viewModel.uiState.value
            val phase = (last as? DriverHomeUiState.Searching)?.phase
            val shown = when (phase) {
                is SearchPhase.PartnerFound -> phase.partner.id == expected?.id
                SearchPhase.NoPartnerInRange -> expected == null
                else -> false
            }
            if (shown) return
            check(last is DriverHomeUiState.Searching) { "The search ended at ${point.label}: $last" }
            SystemClock.sleep(POLL_MILLIS)
        }
        error(
            "On API ${Build.VERSION.SDK_INT}, the search was $last at ${point.label} while " +
                "${device.currentPackageName} was in front, expected ${expected?.id ?: "no partner"}",
        )
    }

    /** Leaves the app: its screen stops watching and Waze, Google Maps or Home comes in front. */
    private fun leaveTheApp(): String {
        screen?.cancel()
        screen = null
        waitForMain()
        for (packageName in listOf("com.waze", "com.google.android.apps.maps")) {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: continue
            SystemDialogs.grantFirstLaunchPermissions(packageName)
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (device.wait({ it.currentPackageName == packageName }, EmulatorTestSupport.TIMEOUT_MILLIS) == true) {
                return packageName
            }
        }
        device.pressHome()
        val left = device.wait({ it.currentPackageName != context.packageName }, EmulatorTestSupport.TIMEOUT_MILLIS) == true
        check(left) { "Home did not cover ${context.packageName} (still ${device.currentPackageName})" }
        return device.currentPackageName
    }

    private fun waitUntil(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + EmulatorTestSupport.TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(POLL_MILLIS)
        }
        check(condition()) { "Timed out waiting for $description on API ${Build.VERSION.SDK_INT}" }
    }

    private fun waitForMain() {
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { latch.countDown() }
        check(latch.await(5, TimeUnit.SECONDS)) { "The main thread did not run" }
    }

    private companion object {
        /** Three sends past the fused request interval, and the Firestore query. */
        const val DRIVE_TIMEOUT_MILLIS = 40_000L

        /** Past the fused location request interval of 10 seconds. */
        const val LOCATION_SEND_GAP_MILLIS = 11_000L
        const val POLL_MILLIS = 400L
    }
}
