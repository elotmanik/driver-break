package com.elotmanik.driverbreak.driver.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface VoiceOfferUiState {
    /** No offer is shown. */
    data object Hidden : VoiceOfferUiState

    /**
     * The offer is shown and the ✓ and ✗ buttons work. [speaking] is true while
     * it is announced, [listening] while the microphone waits for "oui" or "non".
     */
    data class Showing(
        val offer: VoiceOffer,
        val speaking: Boolean = false,
        val listening: Boolean = false,
    ) : VoiceOfferUiState

    /** The driver answered. Only the first answer counts. Kept until the host acts on it. */
    data class Answered(val offer: VoiceOffer, val answer: OfferAnswer, val source: AnswerSource) : VoiceOfferUiState

    /** Nobody answered in time, so the offer dismissed itself. Kept until the host acts on it. */
    data class Expired(val offer: VoiceOffer) : VoiceOfferUiState
}

/**
 * Announces one offer by voice, then listens for "oui" or "non".
 *
 * The ✓ and ✗ buttons work the whole time the offer is shown, including during
 * the announcement. The first answer wins, whether spoken or tapped: it stops
 * the voice, plays a short sound, and later answers are ignored. Without an
 * answer after [offerTimeoutMillis], the offer dismisses itself.
 */
class VoiceOfferViewModel(
    private val voiceOutput: VoiceOutput,
    private val voiceInput: VoiceInput,
    private val answerSound: AnswerSound,
    private val parser: VoiceAnswerParser = VoiceAnswerParser(),
    private val offerTimeoutMillis: Long = OFFER_TIMEOUT_MILLIS,
) : ViewModel() {

    private val _uiState = MutableStateFlow<VoiceOfferUiState>(VoiceOfferUiState.Hidden)
    val uiState: StateFlow<VoiceOfferUiState> = _uiState.asStateFlow()

    private var offerJob: Job? = null

    /**
     * Shows [offer] and speaks [announcement]. Presenting the offer already
     * shown, or answered or expired but not yet acted on, does nothing, so a
     * configuration change does not repeat it. Once the host has acted on the
     * result, the same offer can be announced again, for example by a later search.
     */
    fun present(offer: VoiceOffer, announcement: String) {
        if (currentOffer() == offer) return
        offerJob?.cancel()
        _uiState.value = VoiceOfferUiState.Showing(offer, speaking = true)
        offerJob = viewModelScope.launch {
            launch {
                delay(offerTimeoutMillis)
                expire(offer)
            }
            voiceOutput.speak(announcement)
            update(offer) { it.copy(speaking = false) }
            listenForAnswer(offer)
        }
    }

    fun onAccept() = answer(OfferAnswer.ACCEPT, AnswerSource.BUTTON)

    fun onDecline() = answer(OfferAnswer.DECLINE, AnswerSource.BUTTON)

    /**
     * The host no longer shows [offer], for example the driver stopped the search.
     * Stops the voice, the microphone and the timeout without an answer, so the
     * next [present] announces again. Does nothing once another offer is shown.
     */
    fun withdraw(offer: VoiceOffer) {
        if (currentOffer() != offer) return
        offerJob?.cancel()
        offerJob = null
        _uiState.value = VoiceOfferUiState.Hidden
    }

    /** The host has acted on the answer or the expiry, so the next [present] announces again. */
    fun onResultDelivered() {
        if (_uiState.value is VoiceOfferUiState.Answered || _uiState.value is VoiceOfferUiState.Expired) {
            _uiState.value = VoiceOfferUiState.Hidden
        }
    }

    private suspend fun listenForAnswer(offer: VoiceOffer) {
        repeat(MAX_LISTEN_ATTEMPTS) {
            if (!voiceInput.canListen()) return
            update(offer) { it.copy(listening = true) }
            val result = voiceInput.listen()
            update(offer) { it.copy(listening = false) }
            when (result) {
                is ListenResult.Heard -> parser.parse(result.candidates)?.let { heard ->
                    answer(heard, AnswerSource.VOICE)
                    return
                }
                ListenResult.NothingHeard -> Unit
                // The buttons stay until the offer expires.
                ListenResult.Unavailable -> return
            }
        }
    }

    private fun answer(answer: OfferAnswer, source: AnswerSource) {
        val showing = _uiState.value as? VoiceOfferUiState.Showing ?: return
        _uiState.value = VoiceOfferUiState.Answered(showing.offer, answer, source)
        // Stops the voice, the microphone and the timeout.
        offerJob?.cancel()
        offerJob = null
        answerSound.play(answer)
    }

    private fun expire(offer: VoiceOffer) {
        if ((_uiState.value as? VoiceOfferUiState.Showing)?.offer != offer) return
        _uiState.value = VoiceOfferUiState.Expired(offer)
        offerJob?.cancel()
        offerJob = null
    }

    private inline fun update(offer: VoiceOffer, change: (VoiceOfferUiState.Showing) -> VoiceOfferUiState.Showing) {
        val showing = _uiState.value as? VoiceOfferUiState.Showing ?: return
        if (showing.offer == offer) _uiState.value = change(showing)
    }

    private fun currentOffer(): VoiceOffer? = when (val state = _uiState.value) {
        VoiceOfferUiState.Hidden -> null
        is VoiceOfferUiState.Showing -> state.offer
        is VoiceOfferUiState.Answered -> state.offer
        is VoiceOfferUiState.Expired -> state.offer
    }

    companion object {
        /** How long an offer stays without an answer, announcement included. */
        const val OFFER_TIMEOUT_MILLIS = 30_000L

        /** One more try when the driver said nothing the recognizer understood. */
        const val MAX_LISTEN_ATTEMPTS = 2

        val Factory = appViewModelFactory {
            VoiceOfferViewModel(it.voiceOutput, it.voiceInput, it.answerSound)
        }
    }
}
