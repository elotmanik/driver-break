package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.ElapsedClock
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.PositionFreshness
import com.elotmanik.driverbreak.driver.navigation.NavigationDestination
import com.elotmanik.driverbreak.driver.navigation.RouteStart
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DriverHomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tracker = FakeLocationTracker()
    private val partners = FakePartnerSearchRepository()
    /** Lazy: viewModelScope needs the main dispatcher that the rule sets before each test. */
    private val voiceInput = FakeVoiceInput()
    private val handoff = FakeNavigationHandoff()
    /** Virtual time of the test scheduler, which runTest and the view model's delays share. */
    private val clock = ElapsedClock { mainDispatcherRule.dispatcher.scheduler.currentTime }
    private val vm by lazy {
        DriverHomeViewModel(tracker, partners, voiceInput, navigationHandoff = handoff, clock = clock)
    }

    /** Moves virtual time forward and runs what is due at the new time. */
    private fun TestScope.advanceBy(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    /** Observes the state as the screen does. */
    private fun TestScope.observe(): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    @Test
    fun locationIsNotRequestedBeforeActivation() = runTest {
        observe()

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(0, tracker.startCount)
    }

    @Test
    fun activationWithPermissionStartsTheSearch() = runTest {
        observe()

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
        assertEquals(0, partners.requests.size)
    }

    @Test
    fun aPositionWithNoPartnerInRangeIsShown() = runTest {
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)
        assertEquals(listOf(48.85 to 2.35), partners.requests)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun activationWithoutPermissionAsksAndDoesNotRequestLocation() = runTest {
        tracker.permissionGranted = false
        observe()

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.AskingPermission(requestShown = false), vm.uiState.value)
        assertEquals(0, tracker.startCount)
    }

    @Test
    fun permissionRequestIsShownOnlyOnce() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()

        vm.onPermissionRequestShown()

        assertEquals(DriverHomeUiState.AskingPermission(requestShown = true), vm.uiState.value)
    }

    @Test
    fun grantingThePermissionStartsTheSearch() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        tracker.permissionGranted = true
        vm.onPermissionResult(granted = true)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun denyingThePermissionExplainsAndDoesNotRequestLocation() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        vm.onPermissionResult(granted = false)

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
        assertEquals(0, tracker.startCount)
    }

    @Test
    fun permissionResultWithoutActivationDoesNotStartTheSearch() = runTest {
        observe()

        vm.onPermissionResult(granted = true)

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(0, tracker.startCount)
    }

    @Test
    fun stoppingTheSearchStopsLocation() = runTest {
        observe()
        vm.onLookingForFood()

        vm.onStopSearch()

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun driverCanActivateAgainAfterStopping() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onStopSearch()

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(2, tracker.startCount)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun locationStopsWhenTheScreenStopsObservingAndResumesWhenItReturns() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        assertEquals(1, tracker.activeCount)

        screen.cancel()
        assertEquals(0, tracker.activeCount)

        observe()
        assertEquals(1, tracker.activeCount)
        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
    }

    @Test
    fun stoppingWhileAwayDoesNotRestartLocationOnReturn() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()
        vm.onStopSearch()

        observe()

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(1, tracker.startCount)
    }

    @Test
    fun repeatedPositionsDoNotRestartTheLocationRequest() = runTest {
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35))
        tracker.send(LocationUpdate.Position(48.86, 2.36))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)
        assertEquals(1, tracker.startCount)
        assertEquals(1, tracker.activeCount)
        assertEquals(2, partners.requests.size)
    }

    @Test
    fun aPositionFromBeforeLeavingTheScreenIsForgottenOnReturn() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        screen.cancel()

        observe()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(2, tracker.startCount)
    }

    @Test
    fun activationWithoutAnObserverWaitsForTheScreen() = runTest {
        vm.onLookingForFood()
        assertEquals(0, tracker.startCount)

        observe()

        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun driverCanRetryAfterLocationBecameUnavailable() = runTest {
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Unavailable)

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(2, tracker.startCount)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun unavailableLocationEndsTheSearchWithAMessage() = runTest {
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Unavailable)

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun permissionLostDuringTheSearchEndsItWithAMessage() = runTest {
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.PermissionMissing)

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aPositionTooOldToUseGoesBackToFindingThePosition() = runTest {
        val partner = partner("marco")
        partners.handler = { _, _ -> Outcome.Success(partner) }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        advanceBy(PositionFreshness.MAX_POSITION_AGE_MILLIS - 1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)), vm.uiState.value)

        advanceBy(1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aPositionAlreadyTooOldWhenItArrivesIsNotSearchedFrom() = runTest {
        observe()
        advanceBy(PositionFreshness.MAX_POSITION_AGE_MILLIS)
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35, fixedAtElapsedMillis = 0L))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
        assertEquals(0, partners.requests.size)
    }

    @Test
    fun aRecentFixIsSearchedFromAndAgesFromWhenItWasFixed() = runTest {
        observe()
        advanceBy(10_000)
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35, fixedAtElapsedMillis = 5_000L))
        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)

        advanceBy(PositionFreshness.MAX_POSITION_AGE_MILLIS - 5_000)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
    }

    @Test
    fun aLateFixOlderThanThePositionInUseIsIgnored() = runTest {
        observe()
        advanceBy(10_000)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, fixedAtElapsedMillis = 10_000L))
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second, fixedAtElapsedMillis = 5_000L))
        assertEquals(1, partners.requests.size)

        // The age still counts from the newer fix.
        advanceBy(PositionFreshness.MAX_POSITION_AGE_MILLIS - 1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)
        advanceBy(1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
    }

    @Test
    fun aShortSignalLossDoesNotEndTheSearch() = runTest {
        val partner = partner("marco")
        partners.handler = { _, _ -> Outcome.Success(partner) }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        // A tunnel: no position for most of the time limit.
        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)

        // Out of the tunnel, at the same place: the search queries again.
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        assertEquals(2, partners.requests.size)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)), vm.uiState.value)

        // The time limit now counts from the new position.
        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun noFreshPositionWithinTheTimeLimitEndsTheSearchWithAMessage() = runTest {
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS)

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_position_timeout), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun noFirstPositionWithinTheTimeLimitEndsTheSearchWithAMessage() = runTest {
        observe()
        vm.onLookingForFood()

        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)

        advanceBy(1)
        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_position_timeout), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aStoppedSearchDoesNotTimeOutLater() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onStopSearch()

        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS)

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
    }

    @Test
    fun theTimeLimitStartsAgainWhenTheScreenReturns() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)
        screen.cancel()

        observe()
        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)

        assertEquals(DriverHomeUiState.Searching(SearchPhase.FindingPosition), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun thePartnerFromTheSearchIsShown() = runTest {
        val partner = partner("marco")
        partners.handler = { _, _ -> Outcome.Success(partner) }
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aSearchFailureEndsTheSearchWithAMessage() = runTest {
        partners.handler = { _, _ -> Outcome.Failure(AppError.NETWORK) }
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_network), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aSmallMovementDoesNotSearchAgain() = runTest {
        val partner = partner("marco")
        partners.handler = { _, _ -> Outcome.Success(partner) }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val nearby = Geo.offset(48.85, 2.35, northMeters = 10.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(nearby.first, nearby.second))

        assertEquals(1, partners.requests.size)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)), vm.uiState.value)
    }

    @Test
    fun aLargeMovementSearchesAgain() = runTest {
        val first = partner("marco")
        val second = partner("leo")
        partners.handler = { _, _ ->
            Outcome.Success(if (partners.requests.size == 1) first else second)
        }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second))

        assertEquals(2, partners.requests.size)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(second)), vm.uiState.value)
    }

    @Test
    fun aLaterSearchKeepsTheEmptyResultUntilItFinishes() = runTest {
        val gate = CompletableDeferred<Unit>()
        val partner = partner("marco")
        partners.handler = { _, _ ->
            if (partners.requests.size == 1) {
                Outcome.Success(null)
            } else {
                gate.await()
                Outcome.Success(partner)
            }
        }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)
        gate.complete(Unit)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(partner)), vm.uiState.value)
    }

    @Test
    fun stoppingDropsAnInFlightResult() = runTest {
        val gate = CompletableDeferred<Unit>()
        partners.handler = { _, _ ->
            gate.await()
            Outcome.Success(partner("marco"))
        }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        assertEquals(DriverHomeUiState.Searching(SearchPhase.Querying), vm.uiState.value)

        vm.onStopSearch()
        gate.complete(Unit)

        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    /** Starts a search and lets it find [found] at the first position. */
    private fun TestScope.findPartner(found: PartnerMatch): SearchPhase.PartnerFound {
        partners.handler = { _, _ -> Outcome.Success(found) }
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        return (vm.uiState.value as DriverHomeUiState.Searching).phase as SearchPhase.PartnerFound
    }

    @Test
    fun acceptingStartsTheRouteToTheRestaurantAndEndsTheSearch() = runTest {
        val found = findPartner(partner("marco"))

        vm.onOfferAccepted(requireNotNull(found.offer))

        assertEquals(listOf(NavigationDestination("marco", 48.853, 2.35)), handoff.routes)
        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun acceptingWithoutANavigationAppSaysWhatToDo() = runTest {
        handoff.result = RouteStart.NO_NAVIGATION_APP
        val found = findPartner(partner("marco"))

        vm.onOfferAccepted(requireNotNull(found.offer))

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_no_navigation_app), vm.uiState.value)
    }

    @Test
    fun acceptingWithoutAChosenAppAsksToChooseOne() = runTest {
        handoff.result = RouteStart.NO_CHOICE
        val found = findPartner(partner("marco"))

        vm.onOfferAccepted(requireNotNull(found.offer))

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_navigation_app_not_chosen), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun acceptingAnOfferNoLongerOnScreenDoesNothing() = runTest {
        val found = findPartner(partner("marco"))
        vm.onStopSearch()

        vm.onOfferAccepted(requireNotNull(found.offer))

        assertEquals(emptyList<NavigationDestination>(), handoff.routes)
        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
    }

    @Test
    fun aSecondAcceptWhileTheRouteStartsOpensItOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slowHandoff = FakeNavigationHandoff(gate = gate)
        val viewModel = DriverHomeViewModel(tracker, partners, voiceInput, navigationHandoff = slowHandoff)
        partners.handler = { _, _ -> Outcome.Success(partner("marco")) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val offer = requireNotNull(
            ((viewModel.uiState.value as DriverHomeUiState.Searching).phase as SearchPhase.PartnerFound).offer,
        )

        viewModel.onOfferAccepted(offer)
        viewModel.onOfferAccepted(offer)
        gate.complete(Unit)

        assertEquals(1, slowHandoff.routes.size)
    }

    @Test
    fun aDeclinedPartnerStaysOnScreenAndIsNotAnnouncedAgain() = runTest {
        val marco = partner("marco")
        val found = findPartner(marco)

        vm.onOfferDeclined(requireNotNull(found.offer))
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)
        tracker.send(LocationUpdate.Position(moved.first, moved.second))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(marco, offer = null)), vm.uiState.value)
        assertEquals(emptyList<NavigationDestination>(), handoff.routes)
    }

    @Test
    fun anExpiredOfferIsNotAnnouncedAgainButAnotherPartnerIs() = runTest {
        val marco = partner("marco")
        val leo = partner("leo")
        val found = findPartner(marco)
        partners.handler = { _, _ -> Outcome.Success(leo) }

        vm.onOfferDismissed(requireNotNull(found.offer))
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)
        tracker.send(LocationUpdate.Position(moved.first, moved.second))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(leo)), vm.uiState.value)
    }

    @Test
    fun theSamePartnerFoundCloserKeepsTheOfferBeingAnnounced() = runTest {
        val marco = partner("marco")
        val found = findPartner(marco)
        val closer = marco.copy(distanceMeters = 250)
        partners.handler = { _, _ -> Outcome.Success(closer) }

        val moved = Geo.offset(48.85, 2.35, northMeters = 60.0, eastMeters = 0.0)
        tracker.send(LocationUpdate.Position(moved.first, moved.second))

        assertEquals(
            DriverHomeUiState.Searching(SearchPhase.PartnerFound(closer, offer = found.offer)),
            vm.uiState.value,
        )
    }

    @Test
    fun aNewSearchAnnouncesAPartnerDeclinedBefore() = runTest {
        val marco = partner("marco")
        val found = findPartner(marco)
        vm.onOfferDeclined(requireNotNull(found.offer))
        vm.onStopSearch()

        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(marco)), vm.uiState.value)
    }

    private fun partner(id: String) = PartnerMatch(
        id = id,
        name = id,
        distanceMeters = 300,
        offerText = "sandwich",
        parkingInfo = "stationnement souvent disponible",
        latitude = 48.853,
        longitude = 2.35,
    )

    @Test
    fun withLocationGrantedAMissingMicrophoneIsAskedAndTheSearchStillStarts() = runTest {
        observe()
        voiceInput.microphoneGranted = false

        vm.onLookingForFood()
        assertEquals(
            DriverHomeUiState.AskingPermission(location = false, microphone = true),
            vm.uiState.value,
        )
        vm.onPermissionRequestShown()
        // The dialog asked for the microphone only, so there is no location result.
        vm.onPermissionResult(granted = false)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aRefusedMicrophoneIsNotAskedAgainOnTheNextSearch() = runTest {
        observe()
        voiceInput.microphoneGranted = false
        vm.onLookingForFood()
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = false)
        vm.onStopSearch()

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
    }

    @Test
    fun withoutLocationTheMicrophoneIsAskedInTheSameDialog() = runTest {
        observe()
        tracker.permissionGranted = false
        voiceInput.microphoneGranted = false

        vm.onLookingForFood()
        assertEquals(
            DriverHomeUiState.AskingPermission(location = true, microphone = true),
            vm.uiState.value,
        )
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = true)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
    }

    @Test
    fun aRefusedMicrophoneWithLocationGrantedIsNotALocationError() = runTest {
        observe()
        tracker.permissionGranted = false
        voiceInput.microphoneGranted = false
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        // Location allowed, microphone refused.
        vm.onPermissionResult(granted = true)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
    }

    @Test
    fun refusingLocationStillEndsTheSearchWhenTheMicrophoneWasAskedToo() = runTest {
        observe()
        tracker.permissionGranted = false
        voiceInput.microphoneGranted = false
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        vm.onPermissionResult(granted = false)

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
    }

    private class FakePartnerSearchRepository : PartnerSearchRepository {
        val requests = mutableListOf<Pair<Double, Double>>()
        var handler: suspend (Double, Double) -> Outcome<PartnerMatch?> = { _, _ -> Outcome.Success(null) }

        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> {
            requests += latitude to longitude
            return handler(latitude, longitude)
        }
    }
}
