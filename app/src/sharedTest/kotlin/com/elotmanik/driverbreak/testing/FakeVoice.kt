package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.driver.voice.AnswerSound
import com.elotmanik.driverbreak.driver.voice.ListenResult
import com.elotmanik.driverbreak.driver.voice.OfferAnswer
import com.elotmanik.driverbreak.driver.voice.VoiceInput
import com.elotmanik.driverbreak.driver.voice.VoiceOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Records what would be spoken. With [holdSpeech], each announcement lasts
 * until [finishSpeaking], so a test can answer during it.
 */
class FakeVoiceOutput(
    private val holdSpeech: Boolean = false,
    private val voiceAvailable: Boolean = true,
) : VoiceOutput {
    val spoken: MutableList<String> = CopyOnWriteArrayList()
    private val stops = AtomicInteger()
    private val speaking = AtomicBoolean()
    private val finished = CompletableDeferred<Unit>()

    /** Announcements cut short by an answer, the timeout or the screen going away. */
    val stopCount: Int get() = stops.get()
    val isSpeaking: Boolean get() = speaking.get()

    override suspend fun speak(text: String): Boolean {
        spoken += text
        if (!voiceAvailable) return false
        if (!holdSpeech) return true
        speaking.set(true)
        try {
            finished.await()
            return true
        } catch (e: CancellationException) {
            stops.incrementAndGet()
            throw e
        } finally {
            speaking.set(false)
        }
    }

    fun finishSpeaking() {
        finished.complete(Unit)
    }
}

/** Hands the next queued result to each [listen] call, waiting until one is queued. */
class FakeVoiceInput(var microphoneGranted: Boolean = true) : VoiceInput {
    private val results = Channel<ListenResult>(Channel.UNLIMITED)
    private val listens = AtomicInteger()
    private val cancels = AtomicInteger()
    private val listening = AtomicBoolean()

    val listenCount: Int get() = listens.get()
    val cancelCount: Int get() = cancels.get()
    val isListening: Boolean get() = listening.get()

    override fun canListen(): Boolean = microphoneGranted

    override fun shouldRequestMicrophone(): Boolean = !microphoneGranted

    override suspend fun listen(): ListenResult {
        listens.incrementAndGet()
        listening.set(true)
        try {
            return results.receive()
        } catch (e: CancellationException) {
            cancels.incrementAndGet()
            throw e
        } finally {
            listening.set(false)
        }
    }

    fun hear(vararg candidates: String) {
        results.trySend(ListenResult.Heard(candidates.toList()))
    }

    fun hearNothing() {
        results.trySend(ListenResult.NothingHeard)
    }

    fun fail() {
        results.trySend(ListenResult.Unavailable)
    }
}

class FakeAnswerSound : AnswerSound {
    val played: MutableList<OfferAnswer> = CopyOnWriteArrayList()

    override fun play(answer: OfferAnswer) {
        played += answer
    }
}
