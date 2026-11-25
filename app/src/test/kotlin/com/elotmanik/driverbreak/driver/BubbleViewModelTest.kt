package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.core.data.Outcome
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.BubbleSession
import com.elotmanik.driverbreak.driver.bubble.OfferAnswer
import com.elotmanik.driverbreak.driver.bubble.OfferAnswerListener
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.navigation.NavigationDestination
import com.elotmanik.driverbreak.driver.navigation.NavigationHandoff
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeNavigationHandoff
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
        val (vm, tracker, screen) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()
        // Over another app: the details are not repeated over the driver home (#76).
        screen.cancel()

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
        // No screen acknowledged the hide (#78) in this test, so the request is still up.
        assertEquals(
            DriverHomeUiState.Searching(SearchPhase.PartnerFound(marco), overlayGranted = true, hideApp = true),
            vm.uiState.value,
        )
    }

    @Test
    fun theDetailsAreHiddenWhileTheDriverHomeIsOnScreen() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, screen) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()

        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        assertTrue(overlay.models.last().showButtons)
        assertFalse(overlay.models.last().showDetails)

        screen.cancel()
        assertTrue(overlay.models.last().showDetails)

        observe(vm)
        assertTrue(overlay.models.last().showButtons)
        assertFalse(overlay.models.last().showDetails)
    }

    @Test
    fun acceptingOnTheBubbleStartsTheRouteAndEndsTheSearch() = runTest {
        // Before the hand-off (#8), ✓ only hid the buttons and the search went on.
        val overlay = RecordingBubbleOverlay()
        val handoff = FakeNavigationHandoff()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay, partner = marco, handoff = handoff)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))

        overlay.listener?.onOfferAnswer(accepted = true)

        assertEquals(listOf(NavigationDestination("Chez Marco", 48.853, 2.35)), handoff.routes)
        assertEquals(DriverHomeUiState.Idle(), vm.uiState.value)
        assertFalse(overlay.models.last().active)
        assertEquals(0, tracker.activeCount)
    }

    @Test
    fun aDeclineHidesTheButtonsAndTheDetailsAndSilencesThePrompt() = runTest {
        val declinedOverlay = RecordingBubbleOverlay()
        val (declinedVm, declinedTracker, _) = watching(granted = true, overlay = declinedOverlay, partner = marco)
        declinedVm.onLookingForFood()
        declinedTracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))

        declinedVm.onOfferAnswer(accepted = false)

        val declined = declinedOverlay.models.last()
        assertEquals(OfferAnswer.Declined, declined.answer)
        assertFalse(declined.showButtons)
        assertFalse(declined.showDetails)
        assertEquals(SearchPhase.PartnerFound(marco, offer = null), searching(declinedVm).phase)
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
        val screen = observe(vm)
        vm.onLookingForFood()
        screen.cancel()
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
        // A decline: since the hand-off (#8), an accept ends the search instead.
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        vm.onOfferAnswer(accepted = false)
        val moved = Geo.offset(48.85, 2.35, northMeters = 200.0, eastMeters = 0.0)

        tracker.send(LocationUpdate.Position(moved.first, moved.second, speedMetersPerSecond = 0f))

        assertEquals(OfferAnswer.Declined, overlay.models.last().answer)
        assertFalse(overlay.models.last().showButtons)
    }

    @Test
    fun aDeclineOnTheVoicePromptAlsoHidesTheBubbleButtons() = runTest {
        val overlay = RecordingBubbleOverlay()
        val (vm, tracker, _) = watching(granted = true, overlay = overlay, partner = marco)
        vm.onLookingForFood()
        tracker.send(LocationUpdate.Position(48.85, 2.35, speedMetersPerSecond = 0f))
        val offer = requireNotNull((searching(vm).phase as SearchPhase.PartnerFound).offer)

        vm.onOfferDeclined(offer)

        assertEquals(OfferAnswer.Declined, overlay.models.last().answer)
        assertFalse(overlay.models.last().showButtons)
    }

    @Test
    fun revokingTheOverlayWhileTheScreenIsGoneStopsTracking() = runTest {
        var granted = true
        val overlay = RecordingBubbleOverlay()
        val tracker = FakeLocationTracker()
        val vm = DriverHomeViewModel(
            tracker,
            FakePartnerSearch(),
            FakeVoiceInput(microphoneGranted = true),
            OverlayPermission { granted },
            overlay,
        )
        val screen = observe(vm)
        vm.onLookingForFood()
        assertEquals(1, tracker.activeCount)

        screen.cancel()
        assertEquals(1, tracker.activeCount)

        granted = false
        overlay.revoke()

        assertEquals(0, tracker.activeCount)
        assertFalse(overlay.models.last().active)
    }

    @Test
    fun aClearedViewModelDoesNotWipeTheReplacement() = runTest {
        val session = BubbleSession()
        val overlay = SessionOverlay(session)
        val firstStore = ViewModelStore()
        val secondStore = ViewModelStore()
        newViewModel(firstStore, overlay).onLookingForFood()
        val second = newViewModel(secondStore, overlay)
        observe(second)
        second.onLookingForFood()
        val listener = session.answerListener()
        assertTrue(session.model.value.active)

        firstStore.clear()

        assertSame(listener, session.answerListener())
        assertTrue(session.model.value.active)

        secondStore.clear()

        assertNull(session.answerListener())
        assertFalse(session.model.value.active)
    }

    private fun TestScope.viewModel(granted: Boolean, overlay: RecordingBubbleOverlay): DriverHomeViewModel {
        val (vm, _, _) = watching(granted, overlay, partner = null)
        return vm
    }

    private fun TestScope.watching(
        granted: Boolean,
        overlay: RecordingBubbleOverlay,
        partner: PartnerMatch? = null,
        handoff: NavigationHandoff = NavigationHandoff.NONE,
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
            navigationHandoff = handoff,
        )
        return Triple(vm, tracker, observe(vm))
    }

    private fun TestScope.observe(vm: DriverHomeViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    private fun searching(vm: DriverHomeViewModel) = vm.uiState.value as DriverHomeUiState.Searching

    private fun TestScope.newViewModel(store: ViewModelStore, overlay: BubbleOverlay): DriverHomeViewModel {
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return DriverHomeViewModel(
                    FakeLocationTracker(),
                    FakePartnerSearch(),
                    FakeVoiceInput(microphoneGranted = true),
                    OverlayPermission { true },
                    overlay,
                ) as T
            }
        }
        return ViewModelProvider(store, factory)[DriverHomeViewModel::class.java]
    }

    private class RecordingBubbleOverlay : BubbleOverlay {
        val models = mutableListOf<BubbleModel>()
        var listener: OfferAnswerListener? = null
        private val lost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        override val permissionLost: Flow<Unit> = lost

        override fun update(model: BubbleModel) {
            models += model
        }

        override fun setAnswerListener(listener: OfferAnswerListener?) {
            this.listener = listener
        }

        override fun release(owner: OfferAnswerListener) {
            if (listener !== owner) return
            listener = null
            update(BubbleModel.inactive())
        }

        fun revoke() {
            check(lost.tryEmit(Unit))
        }
    }

    /** The same session the service and a second ViewModel share. */
    private class SessionOverlay(private val session: BubbleSession) : BubbleOverlay {
        override val permissionLost: Flow<Unit> = session.permissionLost

        override fun update(model: BubbleModel) {
            session.model.value = model
        }

        override fun setAnswerListener(listener: OfferAnswerListener?) {
            session.setAnswerListener(listener)
        }

        override fun release(owner: OfferAnswerListener) {
            if (session.release(owner)) update(BubbleModel.inactive())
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
            latitude = 48.853,
            longitude = 2.35,
        )
    }
}
