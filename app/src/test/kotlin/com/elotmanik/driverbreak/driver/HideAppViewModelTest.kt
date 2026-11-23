package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.home.toVoiceOffer
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeNotificationPermission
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The app hides once the search starts with the bubble allowed (#78), never while a
 * permission dialog is still to show, and the voice follows the offer with no screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HideAppViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tracker = FakeLocationTracker()
    private val voiceInput = FakeVoiceInput(microphoneGranted = true)
    private val notifications = FakeNotificationPermission(granted = true)
    private var overlayGranted = true
    private val partners = OnePartnerSearch()

    private val vm by lazy {
        DriverHomeViewModel(
            tracker,
            partners,
            voiceInput,
            overlayPermission = OverlayPermission { overlayGranted },
            navigationHandoff = FakeNavigationHandoff(),
            notificationPermission = notifications,
        )
    }

    private fun TestScope.observe(): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    private fun searching() = vm.uiState.value as DriverHomeUiState.Searching

    @Test
    fun startingTheSearchWithTheBubbleAllowedHidesTheApp() = runTest {
        observe()

        vm.onLookingForFood()

        assertTrue(searching().hideApp)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun withoutTheBubbleTheAppStaysOnScreen() = runTest {
        overlayGranted = false
        observe()

        vm.onLookingForFood()

        assertFalse(searching().hideApp)
    }

    @Test
    fun theAppStaysForThePermissionDialogsAndHidesOnceTheSearchStarts() = runTest {
        tracker.permissionGranted = false
        voiceInput.microphoneGranted = false
        notifications.granted = false
        observe()

        vm.onLookingForFood()
        val asking = vm.uiState.value as DriverHomeUiState.AskingPermission
        assertTrue(asking.location && asking.microphone && asking.notifications)
        vm.onPermissionRequestShown()
        assertTrue(vm.uiState.value is DriverHomeUiState.AskingPermission)

        tracker.permissionGranted = true
        vm.onPermissionResult(granted = true)

        assertTrue(searching().hideApp)
    }

    @Test
    fun aRefusedLocationDoesNotHideTheApp() = runTest {
        tracker.permissionGranted = false
        observe()
        vm.onLookingForFood()
        vm.onPermissionRequestShown()

        vm.onPermissionResult(granted = false)

        assertTrue(vm.uiState.value is DriverHomeUiState.Idle)
    }

    @Test
    fun theAppHidesOncePerSearch() = runTest {
        observe()
        vm.onLookingForFood()

        vm.onAppHidden()
        assertFalse(searching().hideApp)

        // The driver reopens the app and the search goes on: it is not hidden again.
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        assertEquals(SearchPhase.PartnerFound(marco), searching().phase)
        assertFalse(searching().hideApp)
        vm.refreshOverlayPermission()
        assertFalse(searching().hideApp)
    }

    @Test
    fun aNewSearchHidesTheAppAgain() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onAppHidden()
        vm.onStopSearch()

        vm.onLookingForFood()

        assertTrue(searching().hideApp)
    }

    @Test
    fun aSearchEndedBeforeTheAppHidDoesNotHideTheNextScreen() = runTest {
        observe()
        vm.onLookingForFood()
        vm.onStopSearch()
        overlayGranted = false

        vm.onLookingForFood()

        assertFalse(searching().hideApp)
    }

    @Test
    fun theAnnouncedOfferFollowsTheSearchWithoutTheScreen() = runTest {
        val screen = observe()
        vm.onLookingForFood()
        vm.onAppHidden()
        // Hidden: only the bubble and the voice follow the search.
        screen.cancel()
        assertNull(vm.announcedOffer.value)

        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val offer = marco.toVoiceOffer()
        assertEquals(offer, vm.announcedOffer.value)

        vm.onOfferDeclined(offer)
        assertNull(vm.announcedOffer.value)
        assertEquals(SearchPhase.PartnerFound(marco, offer = null), searching().phase)
    }

    @Test
    fun anAcceptedOfferEndsTheAnnouncement() = runTest {
        observe()
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35))
        val offer = requireNotNull(vm.announcedOffer.value)

        vm.onOfferAccepted(offer)

        assertNull(vm.announcedOffer.value)
        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
    }

    private class OnePartnerSearch : PartnerSearchRepository {
        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
            Outcome.Success(marco)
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
