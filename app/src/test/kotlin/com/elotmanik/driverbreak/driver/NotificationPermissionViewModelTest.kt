package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.location.AndroidNotificationPermission
import com.elotmanik.driverbreak.driver.location.NotificationPermission
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeNotificationPermission
import com.elotmanik.driverbreak.testing.FakeSearchForeground
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Notifications are asked when the search starts (#64), so the location
 * service's notification shows on API 33 and up. Only location gates the search.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPermissionViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tracker = FakeLocationTracker()
    private val voiceInput = FakeVoiceInput()
    private val service = FakeSearchForeground()
    private val notifications = FakeNotificationPermission(granted = false)

    private fun newViewModel(permission: NotificationPermission = notifications) = DriverHomeViewModel(
        tracker,
        NoPartnerSearch(),
        voiceInput,
        searchForeground = service,
        notificationPermission = permission,
    )

    /** Lazy: viewModelScope needs the main dispatcher that the rule sets before each test. */
    private val vm by lazy { newViewModel() }

    /** Observes the state as the screen does. */
    private fun TestScope.observe(viewModel: DriverHomeViewModel = vm): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

    @Test
    fun missingNotificationsAreAskedOnActivation() = runTest {
        observe()

        vm.onLookingForFood()

        assertEquals(
            DriverHomeUiState.AskingPermission(location = false, notifications = true),
            vm.uiState.value,
        )
        assertEquals(0, tracker.startCount)
        assertFalse(service.running)
    }

    @Test
    fun allowedNotificationsAreNotAsked() = runTest {
        notifications.granted = true
        observe()

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
    }

    @Test
    fun refusingNotificationsStillStartsTheSearchAndTheService() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        // The dialog asked for notifications only, so there is no location result.
        vm.onPermissionResult(granted = false)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertEquals(1, tracker.activeCount)
        assertTrue(service.running)
    }

    @Test
    fun refusedNotificationsAreNotAskedAgainInTheSameSession() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = false)
        vm.onStopSearch()
        assertFalse(service.running)

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertTrue(service.running)
    }

    @Test
    fun aNewSessionAsksAgainForNotificationsStillMissing() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = false)

        val next = newViewModel()
        observe(next)
        next.onLookingForFood()

        assertEquals(
            DriverHomeUiState.AskingPermission(location = false, notifications = true),
            next.uiState.value,
        )
    }

    @Test
    fun notificationsAreAskedInTheSameRequestAsLocationAndTheMicrophone() = runTest {
        tracker.permissionGranted = false
        voiceInput.microphoneGranted = false
        observe()

        vm.onLookingForFood()

        assertEquals(
            DriverHomeUiState.AskingPermission(location = true, microphone = true, notifications = true),
            vm.uiState.value,
        )
        vm.onPermissionRequestShown()
        assertEquals(
            DriverHomeUiState.AskingPermission(
                requestShown = true,
                location = true,
                microphone = true,
                notifications = true,
            ),
            vm.uiState.value,
        )
        // Location allowed, microphone and notifications refused.
        vm.onPermissionResult(granted = true)

        assertEquals(DriverHomeUiState.Searching(), vm.uiState.value)
        assertTrue(service.running)
    }

    @Test
    fun withLocationRefusedTheSearchEndsWhateverTheNotificationAnswer() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        vm.onPermissionResult(granted = false)

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
        assertFalse(service.running)
    }

    @Test
    fun aRefusedLocationIsAskedAgainWithoutTheNotificationsAlreadyAsked() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = false)

        vm.onLookingForFood()

        assertEquals(DriverHomeUiState.AskingPermission(location = true), vm.uiState.value)
    }

    @Test
    fun notificationsAreNotAskedBelowApi33() = runTest {
        val api32 = newViewModel(AndroidNotificationPermission(sdkInt = 32, granted = { false }))
        observe(api32)

        api32.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), api32.uiState.value)
    }

    @Test
    fun notificationsAreAskedFromApi33WhenNotGranted() = runTest {
        val api33 = newViewModel(AndroidNotificationPermission(sdkInt = 33, granted = { false }))
        observe(api33)

        api33.onLookingForFood()

        assertEquals(
            DriverHomeUiState.AskingPermission(location = false, notifications = true),
            api33.uiState.value,
        )
    }

    @Test
    fun grantedNotificationsAreNotAskedFromApi33() = runTest {
        val api37 = newViewModel(AndroidNotificationPermission(sdkInt = 37, granted = { true }))
        observe(api37)

        api37.onLookingForFood()

        assertEquals(DriverHomeUiState.Searching(), api37.uiState.value)
    }

    private class NoPartnerSearch : PartnerSearchRepository {
        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(null)
    }
}
