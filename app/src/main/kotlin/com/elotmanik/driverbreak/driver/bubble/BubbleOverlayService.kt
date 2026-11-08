package com.elotmanik.driverbreak.driver.bubble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the bubble on screen while the driver is in another app.
 * The service is both `location` and `specialUse`: `location` is what lets the
 * search keep receiving foreground fixes with no background-location permission,
 * and `specialUse` is the overlay. This service does not read location itself.
 * It stops when the search ends. It does not restart after process death.
 */
class BubbleOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var window: BubbleWindow? = null
    private var session: BubbleSession? = null
    private var channelReady = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        val bubbleSession = (application as DriverBreakApplication).container.bubbleSession
        session = bubbleSession
        val windowManager = getSystemService(WindowManager::class.java)
            ?: error("WindowManager is required to show the bubble")
        window = BubbleWindow(
            context = this,
            windowManager = windowManager,
            onAnswer = { accepted -> bubbleSession.answerListener()?.onOfferAnswer(accepted) },
        )
        scope.launch {
            bubbleSession.model.collect { model -> apply(model) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        window?.hide()
        window = null
        super.onDestroy()
    }

    private fun apply(model: BubbleModel) {
        val bubble = window ?: return
        if (model.active && Settings.canDrawOverlays(this)) {
            bubble.render(model)
            return
        }
        // The model is still active, so this is a revocation, not the search ending.
        if (model.active) session?.reportPermissionLost()
        bubble.hide()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
            ?: error("NotificationManager is required to keep the bubble in the foreground")
        if (!channelReady) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
            channelReady = true
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle(getString(R.string.bubble_notification_title))
            .setContentText(getString(R.string.bubble_notification_text))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()
        // location: foreground fixes while another app is in front (API 29+).
        // specialUse: the overlay window. That type exists from API 34.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL_ID = "driver_break_bubble"
        const val NOTIFICATION_ID = 7
    }
}
