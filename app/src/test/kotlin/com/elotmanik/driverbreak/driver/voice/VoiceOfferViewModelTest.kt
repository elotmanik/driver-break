package com.elotmanik.driverbreak.driver.voice

import com.elotmanik.driverbreak.testing.FakeAnswerSound
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.FakeVoiceOutput
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceOfferViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val offer = VoiceOffer("r1", "Chez Marco", 200, "stationnement souvent disponible", "café offert")
    private val sound = FakeAnswerSound()
    private var output = FakeVoiceOutput()
    private var input = FakeVoiceInput()

    private val vm by lazy { VoiceOfferViewModel(output, input, sound) }

    private fun TestScope.present() {
        vm.present(offer, ANNOUNCEMENT)
        runCurrent()
    }

    @Test
    fun theOfferIsAnnouncedThenTheMicrophoneListens() = runTest(dispatcher) {
        present()

        assertEquals(listOf(ANNOUNCEMENT), output.spoken)
        assertEquals(VoiceOfferUiState.Showing(offer, listening = true), vm.uiState.value)
        assertEquals(1, input.listenCount)
    }

    @Test
    fun theOfferIsShownWhileItIsAnnounced() = runTest(dispatcher) {
        output = FakeVoiceOutput(holdSpeech = true)
        present()

        assertEquals(VoiceOfferUiState.Showing(offer, speaking = true), vm.uiState.value)
        assertEquals(0, input.listenCount)

        output.finishSpeaking()
        runCurrent()
        assertEquals(VoiceOfferUiState.Showing(offer, listening = true), vm.uiState.value)
    }

    @Test
    fun withdrawingStopsTheVoiceAndTheMicrophoneWithoutAnAnswer() = runTest(dispatcher) {
        output = FakeVoiceOutput(holdSpeech = true)
        present()

        vm.withdraw(offer)
        runCurrent()

        assertEquals(VoiceOfferUiState.Hidden, vm.uiState.value)
        assertEquals(1, output.stopCount)
        assertEquals(0, input.listenCount)
        assertEquals(emptyList<OfferAnswer>(), sound.played)
    }

    @Test
    fun aWithdrawnOfferIsAnnouncedAgainWhenPresentedAgain() = runTest(dispatcher) {
        present()
        vm.withdraw(offer)
        runCurrent()

        present()

        assertEquals(listOf(ANNOUNCEMENT, ANNOUNCEMENT), output.spoken)
    }

    @Test
    fun withdrawingAnotherOfferLeavesTheCurrentOneAlone() = runTest(dispatcher) {
        present()

        vm.withdraw(offer.copy(restaurantId = "r2"))

        assertEquals(VoiceOfferUiState.Showing(offer, listening = true), vm.uiState.value)
    }

    @Test
    fun saying_ouais_acceptsAndPlaysTheSound() = runTest(dispatcher) {
        present()

        input.hear("ouais")
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.ACCEPT, AnswerSource.VOICE), vm.uiState.value)
        assertEquals(listOf(OfferAnswer.ACCEPT), sound.played)
    }

    @Test
    fun saying_nonMerci_declinesAndPlaysTheSound() = runTest(dispatcher) {
        present()

        input.hear("non merci")
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.DECLINE, AnswerSource.VOICE), vm.uiState.value)
        assertEquals(listOf(OfferAnswer.DECLINE), sound.played)
    }

    @Test
    fun aButtonDuringTheAnnouncementAnswersAndStopsTheVoice() = runTest(dispatcher) {
        output = FakeVoiceOutput(holdSpeech = true)
        present()

        vm.onAccept()
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.ACCEPT, AnswerSource.BUTTON), vm.uiState.value)
        assertEquals(1, output.stopCount)
        assertEquals(0, input.listenCount)
        assertEquals(listOf(OfferAnswer.ACCEPT), sound.played)
    }

    @Test
    fun aButtonWhileListeningAnswersAndStopsTheMicrophone() = runTest(dispatcher) {
        present()

        vm.onDecline()
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.DECLINE, AnswerSource.BUTTON), vm.uiState.value)
        assertEquals(1, input.cancelCount)
    }

    @Test
    fun theFirstAnswerWins() = runTest(dispatcher) {
        present()

        input.hear("non")
        runCurrent()
        vm.onAccept()
        vm.onDecline()
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.DECLINE, AnswerSource.VOICE), vm.uiState.value)
        assertEquals(listOf(OfferAnswer.DECLINE), sound.played)
    }

    @Test
    fun aButtonBeforeTheVoiceAnswerWins() = runTest(dispatcher) {
        present()

        vm.onAccept()
        input.hear("non")
        runCurrent()

        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.ACCEPT, AnswerSource.BUTTON), vm.uiState.value)
        assertEquals(listOf(OfferAnswer.ACCEPT), sound.played)
    }

    @Test
    fun anUnclearAnswerListensOnceMoreThenLeavesTheButtons() = runTest(dispatcher) {
        present()

        input.hear("bonjour")
        runCurrent()
        assertEquals(2, input.listenCount)
        input.hearNothing()
        runCurrent()

        assertEquals(2, input.listenCount)
        assertEquals(VoiceOfferUiState.Showing(offer), vm.uiState.value)
        vm.onAccept()
        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.ACCEPT, AnswerSource.BUTTON), vm.uiState.value)
    }

    @Test
    fun aFailedRecognitionLeavesTheButtons() = runTest(dispatcher) {
        present()

        input.fail()
        runCurrent()

        assertEquals(1, input.listenCount)
        assertEquals(VoiceOfferUiState.Showing(offer), vm.uiState.value)
    }

    @Test
    fun withoutAnAnswerTheOfferDismissesItself() = runTest(dispatcher) {
        present()

        advanceTimeBy(VoiceOfferViewModel.OFFER_TIMEOUT_MILLIS - 1)
        runCurrent()
        assertTrue(vm.uiState.value is VoiceOfferUiState.Showing)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(VoiceOfferUiState.Expired(offer), vm.uiState.value)
        assertEquals(1, input.cancelCount)
        assertTrue(sound.played.isEmpty())

        vm.onAccept()
        assertEquals(VoiceOfferUiState.Expired(offer), vm.uiState.value)
    }

    @Test
    fun theTimeoutCoversAnAnnouncementThatNeverEnds() = runTest(dispatcher) {
        output = FakeVoiceOutput(holdSpeech = true)
        present()

        advanceTimeBy(VoiceOfferViewModel.OFFER_TIMEOUT_MILLIS + 1)
        runCurrent()

        assertEquals(VoiceOfferUiState.Expired(offer), vm.uiState.value)
        assertEquals(1, output.stopCount)
    }

    @Test
    fun withoutTheMicrophoneTheButtonsStillWork() = runTest(dispatcher) {
        input = FakeVoiceInput(microphoneGranted = false)
        present()

        assertEquals(0, input.listenCount)
        assertEquals(VoiceOfferUiState.Showing(offer), vm.uiState.value)
        vm.onDecline()
        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.DECLINE, AnswerSource.BUTTON), vm.uiState.value)
    }

    @Test
    fun withoutAVoiceTheOfferIsStillShownAndHeard() = runTest(dispatcher) {
        output = FakeVoiceOutput(voiceAvailable = false)
        present()

        assertEquals(VoiceOfferUiState.Showing(offer, listening = true), vm.uiState.value)
    }

    @Test
    fun presentingTheSameOfferAgainBeforeTheHostActsDoesNotRepeatIt() = runTest(dispatcher) {
        present()
        present()
        assertEquals(1, output.spoken.size)

        input.hear("oui")
        runCurrent()
        present()

        assertEquals(1, output.spoken.size)
        assertEquals(VoiceOfferUiState.Answered(offer, OfferAnswer.ACCEPT, AnswerSource.VOICE), vm.uiState.value)
    }

    @Test
    fun onceTheHostActedTheSameOfferCanBeAnnouncedAgain() = runTest(dispatcher) {
        present()
        input.hear("non")
        runCurrent()
        vm.onResultDelivered()
        assertEquals(VoiceOfferUiState.Hidden, vm.uiState.value)

        present()

        assertEquals(listOf(ANNOUNCEMENT, ANNOUNCEMENT), output.spoken)
        assertEquals(VoiceOfferUiState.Showing(offer, listening = true), vm.uiState.value)
    }

    @Test
    fun aNewOfferReplacesTheOneShown() = runTest(dispatcher) {
        present()
        val next = offer.copy(restaurantId = "r2", name = "Le Bistrot")

        vm.present(next, "Le Bistrot")
        runCurrent()

        assertEquals(1, input.cancelCount)
        assertEquals(listOf(ANNOUNCEMENT, "Le Bistrot"), output.spoken)
        assertEquals(VoiceOfferUiState.Showing(next, listening = true), vm.uiState.value)
        assertFalse(sound.played.isNotEmpty())
    }

    private companion object {
        const val ANNOUNCEMENT = "Chez Marco, à 200 mètres. Voulez-vous y aller ?"
    }
}
