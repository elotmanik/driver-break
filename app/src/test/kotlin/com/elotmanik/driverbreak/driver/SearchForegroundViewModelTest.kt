package com.elotmanik.driverbreak.driver

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.ElapsedClock
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.PositionFreshness
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeSearchForeground
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The location foreground service (#30): started only by the driver's
 * activation, kept while the driver home is gone, stopped by every end of the
 * search. The service itself is covered by SearchLocationServiceTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchForegroundViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tracker = FakeLocationTracker()
    private val partners = SwitchablePartnerSearch()
    private val service = FakeSearchForeground()
    private val handoff = FakeNavigationHandoff()
    private val clock = ElapsedClock { mainDispatcherRule.dispatcher.scheduler.currentTime }
    private val store = ViewModelStore()
    private val vm by lazy { newViewModel(store) }

    private fun newViewModel(owner: ViewModelStore, foreground: FakeSearchForeground = service): DriverHomeViewModel =
        ViewModelProvider(
            owner,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return DriverHomeViewModel(
                        tracker,
                        partners,
                        FakeVoiceInput(microphoneGranted = true),
                        navigationHandoff = handoff,
                        clock = clock,
                        searchForeground = foreground,
                    ) as T
                }
            },
        )[DriverHomeViewModel::class.java]

    private fun TestScope.observe(target: DriverHomeViewModel = vm): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { target.uiState.collect {} }

    private fun TestScope.advanceBy(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun theServiceDoesNotStartBeforeActivation() = runTest {
        observe()

        assertEquals(0, service.startCount)
        assertFalse(service.running)
    }

    @Test
    fun activationStartsTheServiceOnce() = runTest {
        observe()

        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertTrue(service.running)
        assertEquals(1, service.startCount)
    }

    @Test
    fun theSearchKeepsItsLocationRequestWhenTheScreenLeaves() = runTest {
        val screen = observe()
        vm.onLookingForFood()

        screen.cancel()
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertTrue(service.running)
        assertEquals(1, tracker.activeCount)
        assertEquals(1, tracker.startCount)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.NoPartnerInRange), vm.uiState.value)
    }

    @Test
    fun aPartnerIsFoundWhileTheScreenIsGone() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()

        partners.result = Outcome.Success(marco)
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(marco)), vm.uiState.value)
    }

    @Test
    fun stoppingTheSearchInTheBackgroundStopsTheServiceAndLocation() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()

        vm.onStopSearch()

        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun acceptingAnOfferStopsTheService() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()
        partners.result = Outcome.Success(marco)
        tracker.send(LocationUpdate.Position(48.85, 2.35))

        vm.onOfferAnswer(accepted = true)

        assertEquals(1, handoff.routes.size)
        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun turningLocationOffInTheBackgroundStopsTheService() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()

        tracker.send(LocationUpdate.Unavailable)

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable), vm.uiState.value)
        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun losingThePermissionInTheBackgroundStopsTheService() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()

        tracker.send(LocationUpdate.PermissionMissing)

        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aSearchErrorInTheBackgroundStopsTheService() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()
        partners.result = Outcome.Failure(AppError.NETWORK)

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertTrue(vm.uiState.value is DriverHomeUiState.Idle)
        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun noFreshPositionInTheBackgroundStopsTheService() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        screen.cancel()

        advanceBy(PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS)

        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_position_timeout), vm.uiState.value)
        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun endingTheSessionStopsTheService() = runTest {
        observe()
        vm.onLookingForFood()

        store.clear()

        assertFalse(service.running)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aClearedViewModelDoesNotStopTheNextSessionsSearch() = runTest {
        newViewModel(store).let { first ->
            observe(first)
            first.onLookingForFood()
        }
        val nextStore = ViewModelStore()
        val next = newViewModel(nextStore)
        observe(next)
        next.onLookingForFood()

        store.clear()

        assertTrue(service.running)
        assertSame(next, service.owner)
        nextStore.clear()
        assertFalse(service.running)
    }

    @Test
    fun aRefusedStartKeepsTheSearchOnScreenOnlyAndRetriesWhenTheScreenReturns() = runTest {
        service.refuse = true
        val screen = observe()
        vm.onLookingForFood()
        assertFalse(service.running)

        screen.cancel()
        assertEquals(0, tracker.activeCount)

        service.refuse = false
        observe()

        assertTrue(service.running)
        assertEquals(2, service.startCount)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aNewSearchStartsTheServiceAgain() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onStopSearch()

        vm.onLookingForFood()

        assertTrue(service.running)
        assertEquals(2, service.startCount)
    }

    private class SwitchablePartnerSearch : PartnerSearchRepository {
        var result: Outcome<PartnerMatch?> = Outcome.Success(null)

        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> = result
    }

    private companion object {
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
