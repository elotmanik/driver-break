package com.elotmanik.driverbreak.driver.bubble

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Starts [BubbleOverlayService] while the bubble should be visible. */
class ForegroundBubbleOverlay(
    context: Context,
    private val session: BubbleSession,
) : BubbleOverlay {
    private val appContext = context.applicationContext

    override fun update(model: BubbleModel) {
        session.model.value = model
        val intent = Intent(appContext, BubbleOverlayService::class.java)
        if (model.active && Settings.canDrawOverlays(appContext)) {
            ContextCompat.startForegroundService(appContext, intent)
        } else {
            appContext.stopService(intent)
        }
    }

    override fun setAnswerListener(listener: OfferAnswerListener?) {
        session.answerListener = listener
    }
}
