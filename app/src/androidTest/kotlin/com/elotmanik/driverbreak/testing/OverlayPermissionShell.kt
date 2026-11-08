package com.elotmanik.driverbreak.testing

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry

/** Grants or revokes "display over other apps" for the app under test. */
object OverlayPermissionShell {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    fun setAllowed(allowed: Boolean) {
        val mode = if (allowed) "allow" else "deny"
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode")
        val deadline = SystemClock.uptimeMillis() + EmulatorTestSupport.TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline && Settings.canDrawOverlays(context) != allowed) {
            SystemClock.sleep(POLL_MILLIS)
        }
        check(Settings.canDrawOverlays(context) == allowed) {
            "SYSTEM_ALERT_WINDOW did not become $mode"
        }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).use { it.readBytes() }
    }

    private const val POLL_MILLIS = 50L
}
