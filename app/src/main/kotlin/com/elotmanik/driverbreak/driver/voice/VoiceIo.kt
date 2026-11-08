package com.elotmanik.driverbreak.driver.voice

/**
 * Speaks the announcement. Behind an interface so integration tests use a fake.
 */
interface VoiceOutput {
    /**
     * Speaks [text] and returns once it has been said, or could not be. Cancelling
     * the call stops the speech. Returns false when no voice is available: the
     * offer stays on screen with its buttons.
     */
    suspend fun speak(text: String): Boolean
}

/** Listens for the driver's spoken answer. Behind an interface so integration tests use a fake. */
interface VoiceInput {
    /** False without the microphone permission or a speech recognizer on the phone. */
    fun canListen(): Boolean

    /** True when the phone can recognize speech but the microphone permission is missing. */
    fun shouldRequestMicrophone(): Boolean

    /**
     * Listens for one utterance. Cancelling the call stops listening.
     * Nothing heard is kept, logged or sent anywhere by the app.
     */
    suspend fun listen(): ListenResult
}

sealed interface ListenResult {
    /** What the recognizer heard, most likely first. */
    data class Heard(val candidates: List<String>) : ListenResult

    /** The driver said nothing the recognizer could match. */
    data object NothingHeard : ListenResult

    /** Recognition failed, for example with no network or a busy recognizer. */
    data object Unavailable : ListenResult
}

/** The short sound that confirms an answer. */
interface AnswerSound {
    fun play(answer: OfferAnswer)
}
