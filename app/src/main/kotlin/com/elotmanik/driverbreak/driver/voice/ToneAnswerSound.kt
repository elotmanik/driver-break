package com.elotmanik.driverbreak.driver.voice

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.elotmanik.driverbreak.BuildConfig

/** A short system tone: a rising one for yes, a lower one for no. No sound file needed. */
class ToneAnswerSound : AnswerSound {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun play(answer: OfferAnswer) {
        val tone = when (answer) {
            OfferAnswer.ACCEPT -> ToneGenerator.TONE_PROP_ACK
            OfferAnswer.DECLINE -> ToneGenerator.TONE_PROP_NACK
        }
        val generator = try {
            // The media stream, like the announcement: notification volume is often off in a car.
            ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME)
        } catch (e: RuntimeException) {
            // Some phones refuse a tone while the audio system is busy. The answer still counts.
            if (BuildConfig.DEBUG) Log.w(TAG, "No answer tone: ${e.javaClass.simpleName}")
            return
        }
        generator.startTone(tone, TONE_MILLIS)
        mainHandler.postDelayed(generator::release, TONE_MILLIS + RELEASE_MARGIN_MILLIS)
    }

    private companion object {
        const val TAG = "AnswerSound"
        const val VOLUME = 80
        const val TONE_MILLIS = 200
        const val RELEASE_MARGIN_MILLIS = 100L
    }
}
