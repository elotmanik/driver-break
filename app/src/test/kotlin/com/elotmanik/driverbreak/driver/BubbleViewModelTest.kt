package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.OfferAnswer
import com.elotmanik.driverbreak.driver.bubble.OfferAnswerListener
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.search.Geo
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
class BubbleViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun theBubbleStaysHiddenUntilDisplayOverOtherAppsIsAllowed() = runTest {
        val overlay = RecordingBubbleOverlay()
        val vm = viewModel(granted = false, overlay = overlay)

        vm.onLookingForFood()

        assertFalse(overlay.models.last().active)
        assertFalse(searching(vm).overlayGranted)
    }

    @Test
    fun anAllowedOverlayKeepsTheBubbleAndTheSearchWhenTheScreenLeaves() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, screen) = watching(granted = true, overlay = overlay)
        vm.onLookingForFood()

        screen.cancel()

        assertTrue(overlay.models.last().active)
        assertEquals(1, tracker.activeCount)
        assertNull(overlay.models.last().partner)
    }

    @Test
    fun stoppingTheSearchRemovesTheBubbleAndStopsLocation() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay)
        vm.onLookingForFood()

        vm.onStopSearch()

        assertFalse(overlay.models.last().active)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun anOfferShowsButtonsAndDetailsOnlyWhileTheCarIsStopped() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = null))
        assertTrue(overlay.models.last().showButtons)
        assertFalse(overlay.models.last().showDetails)

        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 8f))
        assertTrue(overlay.models.last().showButtons)
        assertFalse(overlay.models.last().showDetails)

        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        val shown = overlay.models.last()
        assertTrue(shown.showButtons)
        assertTrue(shown.showDetails)
        assertEquals("marco", shown.partner?.id)
        assertEquals(DriverHomeUiState.Searching(SearchPhase.PartnerFound(marco), overlayGranted = true), vm.uiState.value)
    }

    @Test
    fun acceptAndDeclineHideTheButtonsAndADeclineHidesTheDetails() = runTest {
        val acceptedOverlay = RecordingBubbleOverlay()
        val (acceptedVm, acceptedTracker, _) = watching(granted = true, overlay = acceptedOverlay, partner = marco)
        acceptedVm.onLookingForFood()
        acceptedTracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))

        acceptedOverlay.listener?.onOfferAnswer(accepted = true)

        val accepted = acceptedOverlay.models.last()
        assertEquals(OfferAnswer.Accepted, accepted.answer)
        assertFalse(accepted.showButtons)
        assertTrue(accepted.showDetails)
        assertEquals(SearchPhase.PartnerFound(marco), searching(acceptedVm).phase)

        val declinedOverlay = RecordingBubbleOverlay()
        val (declinedVm, declinedTracker, _) = watching(granted = true, overlay = declinedOverlay, partner = marco)
        declinedVm.onLookingForFood()
        declinedTracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))

        declinedVm.onOfferAnswer(accepted = false)

        val declined = declinedOverlay.models.last()
        assertEquals(OfferAnswer.Declined, declined.answer)
        assertFalse(declined.showButtons)
        assertFalse(declined.showDetails)
        assertEquals(SearchPhase.PartnerFound(marco), searching(declinedVm).phase)
    }

    @Test
    fun aDifferentPartnerAsksAgain() = runTest {
        val partners = FakePartnerSearch()
        val leo = marco.copy(id = "leo", name = "leo")
        partners.handler = { _, _ ->
            Outcome.Success(if (partners.requests.size == 1) marco else leo)
        }
        val overlay = RecordingBubbleOverlay()
        val tracker = FakeLocationTracker()
        val vm = DriverHomeViewModel(
            tracker,
            partners,
            FakeVoiceInput(microphoneGranted = true),
            OverlayPermission { true },
            overlay,
        )
        observe(vm)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        vm.onOfferAnswer(accepted = false)
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second, speedMetersPerSecond = 0f))

        val shown = overlay.models.last()
        assertEquals("leo", shown.partner?.id)
        assertNull(shown.answer)
        assertTrue(shown.showButtons)
        assertTrue(shown.showDetails)
    }

    @Test
    fun theSamePartnerDoesNotAskAgainAfterAnAnswer() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        vm.onOfferAnswer(accepted = true)
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second, speedMetersPerSecond = 0f))

        assertEquals(OfferAnswer.Accepted, overlay.models.last().answer)
        assertFalse(overlay.models.last().showButtons)
    }

    private fun TestScope.viewModel(granted: Boolean, overlay: RecordingBubbleOverlay): DriverHomeViewModel {
        val (vm, _, _) = watching(granted, overlay, partner = null)
        return vm
    }

    private fun TestScope.watching(
        granted: Boolean,
        overlay: RecordingBubbleOverlay,
        partner: PartnerMatch? = null,
    ): Triple<DriverHomeViewModel, FakeLocationTracker, kotlinx.coroutines.Job> {
        val tracker = FakeLocationTracker()
        val partners = FakePartnerSearch().apply {
            handler = { _, _ -> Outcome.Success(partner) }
        }
        val vm = DriverHomeViewModel(
            tracker,
            partners,
            FakeVoiceInput(microphoneGranted = true),
            OverlayPermission { granted },
            overlay,
        )
        return Triple(vm, tracker, observe(vm))
    }

    private fun TestScope.observe(vm: DriverHomeViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    private fun searching(vm: DriverHomeViewModel) = vm.uiState.value as DriverHomeUiState.Searching

    private class RecordingBubbleOverlay : BubbleOverlay {
        val models = mutableListOf<BubbleModel>()
        var listener: OfferAnswerListener? = null

        override fun update(model: BubbleModel) {
            models += model
        }

        override fun setAnswerListener(listener: OfferAnswerListener?) {
            this.listener = listener
        }
    }

    private class FakePartnerSearch : PartnerSearchRepository {
        val requests = mutableListOf<Pair<Double, Double>>()
        var handler: suspend (Double, Double) -> Outcome<PartnerMatch?> = { _, _ -> Outcome.Success(null) }

        override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> {
            requests += latitude to longitude
            return handler(latitude, longitude)
        }
    }

    private companion object {
        val marco = PartnerMatch(
            id = "marco",
            name = "Chez Marco",
            distanceMeters = 300,
            offerText = "sandwich",
            parkingInfo = "stationnement souvent disponible",
        )
    }
}
