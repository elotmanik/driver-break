package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DriverHomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tracker = FakeLocationTracker()
    /** Lazy: viewModelScope needs the main dispatcher that the rule sets before each test. */
    private val vm by lazy { DriverHomeViewModel(tracker) }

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

        assertEquals(DriverHomeUiState.Searching(hasPosition = false), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun receivingAPositionIsShownInTheState() = runTest {
        observe()
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35))

        assertEquals(DriverHomeUiState.Searching(hasPosition = true), vm.uiState.value)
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

        assertEquals(DriverHomeUiState.Searching(hasPosition = true), vm.uiState.value)
        assertEquals(1, tracker.startCount)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aPositionFromBeforeLeavingTheScreenIsForgottenOnReturn() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        screen.cancel()

        observe()

        assertEquals(DriverHomeUiState.Searching(hasPosition = false), vm.uiState.value)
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
}
