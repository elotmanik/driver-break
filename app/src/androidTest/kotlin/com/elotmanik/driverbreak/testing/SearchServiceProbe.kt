package com.elotmanik.driverbreak.testing

import android.app.ActivityManager
import android.app.NotificationManager
import android.os.ParcelFileDescriptor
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

    /**
     * The foreground types Android kept for the running search service, read from
     * the service's own dump (`appliedForegroundType`). Null when that line is absent.
     */
    fun foregroundServiceType(): Int? {
        val component = "${context.packageName}/${SearchLocationService::class.java.name}"
        val dump = shell("dumpsys activity service $component")
        return APPLIED_TYPE.find(dump)?.groupValues?.get(1)?.toInt()
    }

    private fun shell(command: String): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        return ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).use { it.readBytes().decodeToString() }
    }

    private val APPLIED_TYPE = Regex("""appliedForegroundType=(-?\d+)""")

    /** The notification as the drawer lists it. */
    fun notificationShown(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.activeNotifications.any { it.id == SearchNotification.ID }
    }
}
