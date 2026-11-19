package com.elotmanik.driverbreak.testing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import androidx.test.platform.app.InstrumentationRegistry

/** Drops a runtime permission so the test starts from the denied state. */
fun revokeRuntimePermission(permission: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val packageName = instrumentation.targetContext.packageName
    ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("pm revoke $packageName $permission"),
    ).use { it.readBytes() }
}

/** Grants a runtime permission to the app under test, so no system dialog covers it. */
fun grantRuntimePermission(permission: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val packageName = instrumentation.targetContext.packageName
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        instrumentation.uiAutomation.grantRuntimePermission(packageName, permission)
    } else {
        // UiAutomation.grantRuntimePermission(String, String) was added in API 28.
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("pm grant $packageName $permission"),
        ).use { it.readBytes() }
    }
}

/**
 * Allows notifications (#64), so the search notification shows and no system
 * dialog covers the app. A runtime permission from API 33 only: below that,
 * notifications are allowed without it.
 */
fun allowNotifications() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        grantRuntimePermission(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * Whether the driver has not allowed notifications yet, on API 33 and up. Android
 * kills the app when a granted runtime permission is revoked, so a test cannot
 * reset it within one run.
 */
fun notificationsNotAllowedYet(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
}
