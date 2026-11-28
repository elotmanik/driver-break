package com.elotmanik.driverbreak.driver.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.elotmanik.driverbreak.R

/**
 * The one notification shown while a search runs. [SearchLocationService] and
 * the bubble's service both post it under [ID], so the driver sees a single
 * notification. Android keeps it while either service is still in the foreground,
 * and removes it once both have stopped.
 */
object SearchNotification {
    const val ID = 30

    private const val CHANNEL_ID = "driver_break_search"

    /** The bubble's own channel before #30. Removed so it does not linger in the app's settings. */
    private const val OLD_BUBBLE_CHANNEL_ID = "driver_break_bubble"

    fun build(context: Context): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: error("NotificationManager is required to keep the search in the foreground")
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.search_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
            manager.deleteNotificationChannel(OLD_BUBBLE_CHANNEL_ID)
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble)
            // The brand accent, the bubble's disc color, whatever the app's theme (#82).
            .setColor(context.getColor(R.color.brand_petrol))
            .setContentTitle(context.getString(R.string.search_notification_title))
            .setContentText(context.getString(R.string.search_notification_text))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .build()
    }

    /** Brings the driver back to the app, as the launcher icon would. */
    private fun openApp(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(
            context,
            0,
            launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
