package com.elotmanik.driverbreak.driver

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Point
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.home.DriverHomeScreen
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.navigation.NavigationAppViewModel
import com.elotmanik.driverbreak.driver.navigation.NavigationDestination
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.driver.voice.VoiceOfferTestTags
import com.elotmanik.driverbreak.driver.voice.VoiceOfferViewModel
import com.elotmanik.driverbreak.testing.FakeAnswerSound
import com.elotmanik.driverbreak.testing.FakeNavigationAppRepository
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.FakeVoiceOutput
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.SystemDialogs
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * "Je cherche à manger" sends the app to the background once the search starts,
 * so only the bubble shows the offer (#78). The real screen, bubble and overlay
 * permission, with a fake location source, partner search and voice (TESTING.md).
 */
@RunWith(AndroidJUnit4::class)
class HideAppOnSearchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = context.packageName
    private val container = (context.applicationContext as DriverBreakApplication).container
    private val store = ViewModelStore()

    private val tracker = PushedLocationTracker()
    private val voiceInput = FakeVoiceInput(microphoneGranted = true)
    private val sound = FakeAnswerSound()
    private val handoff = FakeNavigationHandoff()
    private val states: MutableList<DriverHomeUiState> = CopyOnWriteArrayList()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var viewModel: DriverHomeViewModel
    private var scenario: ActivityScenario<ComponentActivity>? = null

    @Before
    fun allowTheBubble() {
        SystemDialogs.dismissNotResponding(device)
        OverlayPermissionShell.setAllowed(true)
        // Home behind the app, not a navigation app an earlier class left open: over
        // Google Maps on API 37, UI Automator's tree could miss a bubble button that
        // was drawn on screen for the whole wait.
        device.pressHome()
    }

    @After
    fun endTheSearch() {
        // Clearing the ViewModel releases the bubble, which the next test must not find.
        scope.cancel()
        scenario?.close()
        instrumentation.runOnMainSync { store.clear() }
        container.bubbleOverlay.update(BubbleModel.inactive())
        device.wait(Until.gone(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS)
        OverlayPermissionShell.setAllowed(false)
    }

    @Test
    fun startingTheSearchHidesTheAppAndLeavesOnlyTheBubble() {
        val output = FakeVoiceOutput()
        showScreen(output)

        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)

        waitUntilHidden()
        waitFor("bubble_icon")
        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitFor("bubble_accept")
        waitFor("bubble_decline")
        assertNotEquals(pkg, device.currentPackageName)
        assertTrue("The driver home came back to the front", resumedActivities().isEmpty())
    }

    @Test
    fun theOfferIsAnnouncedAndAcceptedByVoiceWithTheAppHidden() {
        val output = FakeVoiceOutput()
        showScreen(output)
        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)
        waitUntilHidden()

        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))

        waitUntil("the offer to be announced") { output.spoken.isNotEmpty() }
        assertTrue(output.spoken.single(), output.spoken.single().startsWith("Chez Marco"))
        waitUntil("the microphone to listen") { voiceInput.isListening }
        voiceInput.hear("oui")
        waitUntil("the route to start") { handoff.routes.isNotEmpty() }
        assertEquals(listOf(NavigationDestination("Chez Marco", 48.853, 2.35)), handoff.routes)
        waitUntil("the search to end") { viewModel.uiState.value is DriverHomeUiState.Idle }
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS))
        assertTrue("The driver home came back to the front", resumedActivities().isEmpty())
    }

    @Test
    fun saying_non_withTheAppHiddenSilencesTheOfferOnTheBubble() {
        showScreen(FakeVoiceOutput())
        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)
        waitUntilHidden()
        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitFor("bubble_accept")
        waitUntil("the microphone to listen") { voiceInput.isListening }

        voiceInput.hear("non merci")

        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_accept")), TIMEOUT_MILLIS))
        assertNotNull(device.findObject(By.res(pkg, "bubble_icon")))
        val phase = (viewModel.uiState.value as DriverHomeUiState.Searching).phase
        assertEquals(SearchPhase.PartnerFound(marco, offer = null), phase)
        assertTrue(handoff.routes.isEmpty())
    }

    @Test
    fun reopeningTheAppDuringAnOfferShowsOnePairOfButtons() {
        // Held, so the offer is still waiting for an answer when the driver comes back.
        showScreen(FakeVoiceOutput(holdSpeech = true))
        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)
        waitUntilHidden()
        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitFor("bubble_accept")

        reopenTheApp()
        assertEquals(pkg, device.currentPackageName)

        // The bubble keeps ✓ and ✗; the screen shows the offer without its own pair.
        assertNull(device.findObject(By.res(VoiceOfferTestTags.ACCEPT)))
        assertNull(device.findObject(By.res(VoiceOfferTestTags.DECLINE)))
        waitFor("bubble_accept")
        waitFor("bubble_decline")
        // Not sent back again: the driver opened it.
        assertEquals(false, (viewModel.uiState.value as DriverHomeUiState.Searching).hideApp)
        assertEquals(pkg, device.currentPackageName)
    }

    @Test
    fun reopeningTheAppDuringAnOfferLeavesTheScreenClearOfTheBubble() {
        showScreen(FakeVoiceOutput(holdSpeech = true))
        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)
        waitUntilHidden()
        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitFor("bubble_details")

        reopenTheApp()

        // The screen shows the offer once, so the bubble does not repeat it over the stop button.
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_details")), TIMEOUT_MILLIS))
        assertEquals(1, device.findObjects(By.textContains("Chez Marco")).size)
        assertEquals(1, device.findObjects(By.textContains("café offert")).size)
        assertStopButtonClearOfTheBubble()

        // Wherever the driver sticks the bubble, at the stop button's height too.
        val stopY = device.findObject(By.res(DriverHomeTestTags.STOP_SEARCH)).visibleBounds.centerY()
        dragBubbleTo(Point(device.displayWidth * 3 / 4, stopY))
        assertStopButtonClearOfTheBubble()
        dragBubbleTo(Point(device.displayWidth / 4, stopY))
        assertStopButtonClearOfTheBubble()

        tap(DriverHomeTestTags.STOP_SEARCH)
        waitUntil("the search to end") { viewModel.uiState.value is DriverHomeUiState.Idle }
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS))
    }

    @Test
    fun theDetailsComeBackOnTheBubbleWhenTheDriverLeavesTheApp() {
        showScreen(FakeVoiceOutput(holdSpeech = true))
        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)
        waitUntilHidden()
        tracker.send(LocationUpdate.Position(LATITUDE, LONGITUDE, speedMetersPerSecond = 0f))
        waitFor("bubble_details")
        reopenTheApp()
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_details")), TIMEOUT_MILLIS))

        device.pressHome()

        waitUntilHidden()
        waitFor("bubble_details")
    }

    @Test
    fun aJustGrantedLocationHidesTheAppOnceTheRequestIsAnswered() {
        // Granted beforehand, so the request returns at once with no dialog to tap.
        grantRuntimePermission(Manifest.permission.ACCESS_FINE_LOCATION)
        grantRuntimePermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        tracker.permissionGranted = false
        showScreen(FakeVoiceOutput())
        // Every state in order. Only here: a collector counts as the screen watching the search.
        scope.launch { viewModel.uiState.collect { states += it } }

        tap(DriverHomeTestTags.LOOKING_FOR_FOOD)

        waitUntilHidden()
        val asked = states.indexOfFirst { it is DriverHomeUiState.AskingPermission }
        val hidden = states.indexOfFirst { it is DriverHomeUiState.Searching && it.hideApp }
        assertTrue("No permission request before the search: $states", asked >= 0)
        assertTrue("Hidden before the request was answered: $states", hidden > asked)
        waitFor("bubble_icon")
    }

    private fun showScreen(output: FakeVoiceOutput) {
        val provider = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return when (modelClass) {
                        DriverHomeViewModel::class.java -> DriverHomeViewModel(
                            tracker,
                            OnePartnerSearch(),
                            voiceInput,
                            container.overlayPermission,
                            container.bubbleOverlay,
                            handoff,
                        )
                        VoiceOfferViewModel::class.java -> VoiceOfferViewModel(output, voiceInput, sound)
                        else -> NavigationAppViewModel(FakeNavigationAppRepository())
                    } as T
                }
            },
        )
        lateinit var voice: VoiceOfferViewModel
        lateinit var navigation: NavigationAppViewModel
        instrumentation.runOnMainSync {
            viewModel = provider[DriverHomeViewModel::class.java]
            voice = provider[VoiceOfferViewModel::class.java]
            navigation = provider[NavigationAppViewModel::class.java]
        }
        // A plain activity, not a Compose test rule: the rule runs effects only when the
        // test syncs with it, and the hide and the voice must run as they do in the app.
        val launched = ActivityScenario.launch(ComponentActivity::class.java)
        scenario = launched
        launched.onActivity { activity ->
            activity.setContent {
                DriverBreakTheme {
                    // So UI Automator finds the screen's test tags.
                    Box(Modifier.semantics { testTagsAsResourceId = true }) {
                        DriverHomeScreen(
                            onShowQr = {},
                            onSignOut = {},
                            viewModel = viewModel,
                            navigationAppViewModel = navigation,
                            voiceOfferViewModel = voice,
                        )
                    }
                }
            }
        }
    }

    private fun reopenTheApp() {
        context.startActivity(
            Intent(context, ComponentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        )
        waitUntil("the driver home to come back") { resumedActivities().isNotEmpty() }
        assertNotNull(device.wait(Until.findObject(By.res(DriverHomeTestTags.PARTNER_FOUND)), TIMEOUT_MILLIS))
    }

    private fun dragBubbleTo(target: Point) {
        waitFor("bubble_icon")
        device.findObject(By.res(pkg, "bubble_icon")).drag(target, DRAG_SPEED)
        val right = target.x > device.displayWidth / 2
        // The accessibility bounds can trail the window on API 37 (TESTING.md).
        waitUntil("the bubble to stick to the ${if (right) "right" else "left"} edge") {
            val bounds = device.findObject(By.res(pkg, "bubble_icon"))?.visibleBounds
            // The height too: on the edge it started from, stale bounds would pass, and the
            // next drag would start where the icon no longer is.
            bounds != null && abs(bounds.centerY() - target.y) < DROP_SLOP_PX &&
                if (right) bounds.right >= device.displayWidth else bounds.left <= 0
        }
    }

    private fun assertStopButtonClearOfTheBubble() {
        val stop = device.findObject(By.res(DriverHomeTestTags.STOP_SEARCH)).visibleBounds
        listOf("bubble_accept", "bubble_icon", "bubble_decline").forEach { id ->
            waitFor(id)
            val bubble = device.findObject(By.res(pkg, id)).visibleBounds
            // On the sides, not just above or below, so the bubble's height does not matter.
            assertTrue(
                "$id ${bubble.toShortString()} overlaps the stop button ${stop.toShortString()}",
                bubble.left >= stop.right || bubble.right <= stop.left,
            )
        }
    }

    private fun tap(tag: String) {
        val button = device.wait(Until.findObject(By.res(tag)), TIMEOUT_MILLIS)
        assertNotNull("$tag is not on screen", button)
        button.click()
    }

    private fun waitUntilHidden() {
        val left = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        assertTrue("The app stayed in front on API ${Build.VERSION.SDK_INT}", left)
        waitUntil("the driver home to stop") { resumedActivities().isEmpty() }
    }

    private fun resumedActivities(): Collection<Activity> {
        var resumed: Collection<Activity> = emptyList()
        instrumentation.runOnMainSync {
            resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList()
        }
        return resumed
    }

    private fun waitFor(id: String) {
        if (device.wait(Until.findObject(By.res(pkg, id)), TIMEOUT_MILLIS) != null) return
        throw AssertionError("$id is not on screen: ${viewModel.uiState.value}, bubble ${container.bubbleSession.model.value}")
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (!condition()) {
            if (SystemClock.uptimeMillis() > deadline) throw AssertionError("Timed out waiting for $what")
            SystemClock.sleep(POLL_MILLIS)
        }
    }

    private class PushedLocationTracker : LocationTracker {
        private val updates = MutableSharedFlow<LocationUpdate>(replay = 1)

        @Volatile
        var permissionGranted = true

        override fun hasPermission(): Boolean = permissionGranted

        override fun updates(): Flow<LocationUpdate> = updates

        fun send(update: LocationUpdate) {
            updates.tryEmit(update)
        }
    }

    private class OnePartnerSearch : PartnerSearchRepository {
        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(marco)
    }

    private companion object {
        const val LATITUDE = 48.85
        const val LONGITUDE = 2.35
        const val TIMEOUT_MILLIS = 15_000L
        const val POLL_MILLIS = 100L
        const val DRAG_SPEED = 400
        const val DROP_SLOP_PX = 40

        val marco = PartnerMatch(
            id = "marco",
            name = "Chez Marco",
            distanceMeters = 300,
            offerText = "café offert",
            parkingInfo = "stationnement souvent disponible",
            latitude = 48.853,
            longitude = 2.35,
        )
    }
}
