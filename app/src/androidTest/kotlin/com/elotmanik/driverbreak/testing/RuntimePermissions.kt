package com.elotmanik.driverbreak.testing

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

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
