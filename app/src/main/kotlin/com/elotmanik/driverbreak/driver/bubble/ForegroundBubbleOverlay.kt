package com.elotmanik.driverbreak.driver.bubble

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Starts [BubbleOverlayService] when the bubble becomes visible.
 * The service stops itself once the model is inactive, after it has called
 * startForeground. Stopping it from here can race that call.
 */
class ForegroundBubbleOverlay(
    context: Context,
    private val session: BubbleSession,
) : BubbleOverlay {
    private val appContext = context.applicationContext
    private val serviceStarted = AtomicBoolean(false)

    override fun update(model: BubbleModel) {
        session.model.value = model
        if (model.active && Settings.canDrawOverlays(appContext)) {
            if (serviceStarted.compareAndSet(false, true)) {
                ContextCompat.startForegroundService(appContext, Intent(appContext, BubbleOverlayService::class.java))
            }
        } else {
            serviceStarted.set(false)
        }
    }

    override fun setAnswerListener(listener: OfferAnswerListener?) {
        session.setAnswerListener(listener)
    }

    override fun release(owner: OfferAnswerListener) {
        if (session.release(owner)) update(BubbleModel.inactive())
    }

    override val permissionLost: Flow<Unit> = session.permissionLost
}
