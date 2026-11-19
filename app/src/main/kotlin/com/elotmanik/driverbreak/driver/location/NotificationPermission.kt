package com.elotmanik.driverbreak.driver.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Whether the search should ask to post [SearchNotification] (#64). From API 33,
 * Android hides that notification until the driver allows notifications, and
 * still runs [SearchLocationService]. The answer never gates the search.
 */
fun interface NotificationPermission {
    fun shouldRequest(): Boolean

    companion object {
        /** Below API 33, and in tests that do not cover this request. */
        val NOT_NEEDED: NotificationPermission = NotificationPermission { false }
    }
}

/**
 * `POST_NOTIFICATIONS` is a runtime permission on API 33 and up only. Below that,
 * the notification shows without it and nothing is asked.
 */
class AndroidNotificationPermission internal constructor(
    private val sdkInt: Int,
    private val granted: () -> Boolean,
) : NotificationPermission {

    constructor(context: Context) : this(Build.VERSION.SDK_INT, grantedIn(context.applicationContext))

    override fun shouldRequest(): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU && !granted()

    private companion object {
        fun grantedIn(appContext: Context): () -> Boolean = {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}
