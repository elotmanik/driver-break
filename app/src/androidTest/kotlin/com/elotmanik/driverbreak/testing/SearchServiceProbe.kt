package com.elotmanik.driverbreak.testing

import android.app.ActivityManager
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.driver.location.SearchLocationService
import com.elotmanik.driverbreak.driver.location.SearchNotification

/** What the search's location service (#30) and its notification (#64) look like from outside. */
object SearchServiceProbe {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Suppress("DEPRECATION")
    fun serviceRunning(): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        // getRunningServices still returns the caller's own services.
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == SearchLocationService::class.java.name && it.foreground
        }
    }

    /** The notification as the drawer lists it. */
    fun notificationShown(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.activeNotifications.any { it.id == SearchNotification.ID }
    }
}
