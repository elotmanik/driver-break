package com.elotmanik.driverbreak.driver.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/** Speaks with the phone's text-to-speech engine, in French. */
class AndroidVoiceOutput(context: Context) : VoiceOutput {

    private val appContext = context.applicationContext
    private val initLock = Mutex()
    private var engine: TextToSpeech? = null
    private val pending = mutableMapOf<String, (Boolean) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** The last utterance handed to the engine. */
    @Volatile
    private var currentUtteranceId: String? = null

    override suspend fun speak(text: String): Boolean {
        val tts = engine() ?: return false
        val utteranceId = UUID.randomUUID().toString()
        return suspendCancellableCoroutine { continuation ->
            synchronized(pending) {
                pending[utteranceId] = { spoken -> if (continuation.isActive) continuation.resume(spoken) }
            }
            continuation.invokeOnCancellation {
                synchronized(pending) { pending.remove(utteranceId) }
                // Posted, so a new offer replacing this one can start its own speech
                // first. QUEUE_FLUSH then drops this utterance, and stop() is skipped:
                // on some engines it also drops a speak() started just before.
                mainHandler.post { if (currentUtteranceId == utteranceId) tts.stop() }
            }
            currentUtteranceId = utteranceId
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS) {
                finish(utteranceId, spoken = false)
            }
        }
    }

    private fun finish(utteranceId: String, spoken: Boolean) {
        val callback = synchronized(pending) { pending.remove(utteranceId) }
        callback?.invoke(spoken)
    }

    /** Starts the engine on first use. Null when the phone has no usable French voice. */
    private suspend fun engine(): TextToSpeech? = initLock.withLock {
        engine?.let { return it }
        val ready = CompletableDeferred<Boolean>()
        val tts = TextToSpeech(appContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        if (!ready.await()) {
            tts.shutdown()
            return null
        }
        val language = tts.setLanguage(Locale.FRANCE)
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.shutdown()
            return null
        }
        // Spoken like navigation instructions, so it lowers the music instead of mixing with it.
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        tts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit

                override fun onDone(utteranceId: String) = finish(utteranceId, spoken = true)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) = finish(utteranceId, spoken = false)

                override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId, spoken = false)

                override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId, spoken = false)
            },
        )
        engine = tts
        tts
    }
}
