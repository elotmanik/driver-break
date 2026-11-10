package com.elotmanik.driverbreak.driver

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.home.DriverHomeContent
import com.elotmanik.driverbreak.driver.home.DriverHomeScreen
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.PositionLimits
import com.elotmanik.driverbreak.driver.navigation.NavigationAppViewModel
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeNavigationAppRepository
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** The real screen and ViewModel with a fake location source. No Firebase needed. */
@RunWith(AndroidJUnit4::class)
class DriverHomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tracker = RecordingLocationTracker()

    private fun showScreen(positionLimits: PositionLimits = PositionLimits()) {
        val viewModel = DriverHomeViewModel(
            tracker,
            IdlePartnerSearch(),
            FakeVoiceInput(microphoneGranted = true),
            navigationHandoff = FakeNavigationHandoff(),
            positionLimits = positionLimits,
        )
        val navigationAppViewModel = NavigationAppViewModel(FakeNavigationAppRepository())
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeScreen(
                    onShowQr = {},
                    onSignOut = {},
                    viewModel = viewModel,
                    navigationAppViewModel = navigationAppViewModel,
                )
            }
        }
    }

    @Test
    fun locationStartsOnlyAfterTheDriverTapsTheButton() {
        showScreen()
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).assertExists()
        composeRule.waitForIdle()
        assertEquals(0, tracker.starts.get())

        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()

        composeRule.onNodeWithTag(DriverHomeTestTags.SEARCHING).assertExists()
        assertEquals(1, tracker.starts.get())
        assertEquals(1, tracker.active.get())
    }

    @Test
    fun aPositionUpdatesTheScreen() {
        showScreen()
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
        composeRule.waitForIdle()

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        composeRule.waitUntil {
            composeRule.onAllNodesWithTag(DriverHomeTestTags.NO_PARTNER).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aPositionThatStopsComingBackEndsTheSearchWithWhatToDo() {
        // Shortened limits so the test runs in seconds. The app uses PositionFreshness.
        showScreen(PositionLimits(maxPositionAgeMillis = 1_000, noFreshPositionTimeoutMillis = 4_000))
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
        composeRule.waitForIdle()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        composeRule.waitUntil {
            composeRule.onAllNodesWithTag(DriverHomeTestTags.NO_PARTNER).fetchSemanticsNodes().isNotEmpty()
        }

        // The signal is lost: the last position gets too old to search from.
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithTag(DriverHomeTestTags.SEARCHING).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(DriverHomeTestTags.NO_PARTNER).assertDoesNotExist()

        // It never returns: the search ends and says what to do.
        val message = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.error_position_timeout)
        composeRule.waitUntil(timeoutMillis = 6_000) {
            composeRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).assertExists()
        assertEquals(0, tracker.active.get())
    }

    @Test
    fun aFoundPartnerShowsTheNameDistanceOfferAndParking() {
        val partner = PartnerMatch(
            id = "marco",
            name = "Chez Marco",
            distanceMeters = 300,
            offerText = "sandwich et boisson à 7 euros",
            parkingInfo = "stationnement souvent disponible",
            latitude = 45.75,
            longitude = 4.85,
        )
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeContent(
                    state = DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)),
                    onLookingForFood = {},
                    onStopSearch = {},
                    onOpenSettings = {},
                    onShowQr = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithTag(DriverHomeTestTags.PARTNER_FOUND).assertTextContains("Chez Marco", substring = true)
        composeRule.onNodeWithTag(DriverHomeTestTags.PARTNER_FOUND).assertTextContains("300", substring = true)
        composeRule.onNodeWithText("sandwich et boisson à 7 euros", substring = true).assertExists()
        composeRule.onNodeWithText("stationnement souvent disponible", substring = true).assertExists()
    }

    @Test
    fun aFoundPartnerIsAnnouncedUntilAnswered() {
        val partner = PartnerMatch("marco", "Chez Marco", 300, "sandwich", "stationnement souvent disponible", 45.75, 4.85)
        var phase by mutableStateOf<SearchPhase.PartnerFound>(SearchPhase.PartnerFound(partner))
        val announced = mutableListOf<String>()
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeContent(
                    state = DriverHomeUiState.Searching(phase),
                    onLookingForFood = {},
                    onStopSearch = {},
                    onOpenSettings = {},
                    onShowQr = {},
                    onSignOut = {},
                    offerPrompt = { offer ->
                        announced += offer.restaurantId
                        Text("prompt", modifier = Modifier.testTag("prompt"))
                    },
                )
            }
        }
        composeRule.onNodeWithTag("prompt").assertExists()
        assertEquals("marco", announced.first())

        phase = phase.copy(offer = null)

        composeRule.onNodeWithTag("prompt").assertDoesNotExist()
        composeRule.onNodeWithTag(DriverHomeTestTags.PARTNER_FOUND).assertExists()
    }

    @Test
    fun stoppingTheSearchStopsLocationAndShowsTheButtonAgain() {
        showScreen()
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
        composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()

        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).assertExists()
        assertEquals(0, tracker.active.get())
    }

    @Test
    fun deniedPermissionShowsTheReasonAndTheSettingsButton() {
        var openedSettings = false
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeContent(
                    state = DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
                    onLookingForFood = {},
                    onStopSearch = {},
                    onOpenSettings = { openedSettings = true },
                    onShowQr = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithTag(CommonTestTags.ERROR_MESSAGE).assertExists()
        composeRule.onNodeWithTag(DriverHomeTestTags.OPEN_SETTINGS).performScrollTo().performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun buttonIsDisabledWhileThePermissionDialogIsOpen() {
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeContent(
                    state = DriverHomeUiState.AskingPermission(requestShown = true),
                    onLookingForFood = {},
                    onStopSearch = {},
                    onOpenSettings = {},
                    onShowQr = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).assertIsNotEnabled()
    }

    @Test
    fun searchingWithoutOverlayPermissionOffersToAllowTheBubble() {
        var requested = false
        showContent(DriverHomeUiState.Searching(), onRequestOverlay = { requested = true })

        composeRule.onNodeWithTag(DriverHomeTestTags.OVERLAY_PERMISSION).performScrollTo().performClick()

        assertTrue(requested)
    }

    @Test
    fun anAllowedOverlayHidesThePermissionButton() {
        showContent(DriverHomeUiState.Searching(overlayGranted = true))

        composeRule.onNodeWithTag(DriverHomeTestTags.OVERLAY_PERMISSION).assertDoesNotExist()
    }

    private fun showContent(
        state: DriverHomeUiState,
        onRequestOverlay: () -> Unit = {},
    ) {
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeContent(
                    state = state,
                    onLookingForFood = {},
                    onStopSearch = {},
                    onOpenSettings = {},
                    onShowQr = {},
                    onSignOut = {},
                    onRequestOverlay = onRequestOverlay,
                )
            }
        }
    }

    private class RecordingLocationTracker : LocationTracker {
        private val updates = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 8)
        val starts = AtomicInteger()
        val active = AtomicInteger()

        override fun hasPermission(): Boolean = true

        override fun updates(): Flow<LocationUpdate> = updates
            .onStart {
                starts.incrementAndGet()
                active.incrementAndGet()
            }
            .onCompletion { active.decrementAndGet() }

        fun send(update: LocationUpdate) {
            updates.tryEmit(update)
        }
    }

    private class IdlePartnerSearch : PartnerSearchRepository {
        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(null)
    }
}
