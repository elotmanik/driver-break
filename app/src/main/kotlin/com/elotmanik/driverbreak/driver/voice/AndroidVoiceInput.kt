package com.elotmanik.driverbreak.driver.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Listens with the phone's speech recognizer, in French. What is heard is
 * only matched against "oui" and "non": it is not kept, logged or sent by the app.
 */
class AndroidVoiceInput(context: Context) : VoiceInput {

    private val appContext = context.applicationContext

    override fun canListen(): Boolean = hasMicrophonePermission() && SpeechRecognizer.isRecognitionAvailable(appContext)

    override fun shouldRequestMicrophone(): Boolean =
        !hasMicrophonePermission() && SpeechRecognizer.isRecognitionAvailable(appContext)

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    // SpeechRecognizer must be created and used on the main thread.
    override suspend fun listen(): ListenResult = withContext(Dispatchers.Main.immediate) {
        if (!canListen()) return@withContext ListenResult.Unavailable
        suspendCancellableCoroutine<ListenResult> { continuation ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            // Only touched on the main thread.
            var destroyed = false
            fun release() {
                if (destroyed) return
                destroyed = true
                recognizer.destroy()
            }
            fun finish(result: ListenResult) {
                release()
                if (continuation.isActive) continuation.resume(result)
            }
            recognizer.setRecognitionListener(
                object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        finish(if (heard.isEmpty()) ListenResult.NothingHeard else ListenResult.Heard(heard))
                    }

                    override fun onError(error: Int) {
                        finish(
                            when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                                -> ListenResult.NothingHeard
                                else -> ListenResult.Unavailable
                            },
                        )
                    }

                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                },
            )
            // Cancellation runs on the canceller's thread, so post back to the main thread.
            continuation.invokeOnCancellation {
                ContextCompat.getMainExecutor(appContext).execute {
                    if (!destroyed) recognizer.cancel()
                    release()
                }
            }
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, RECOGNITION_LANGUAGE)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName),
            )
        }
    }

    private companion object {
        const val RECOGNITION_LANGUAGE = "fr-FR"
        const val MAX_RESULTS = 5
    }
}
