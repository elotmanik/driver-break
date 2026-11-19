package com.elotmanik.driverbreak.testing

import android.Manifest
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * Android hides other apps' overlay windows, the bubble among them, while a
 * permission dialog or an "isn't responding" dialog is in front. The bubble
 * tests keep both out of the way.
 */
object SystemDialogs {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val waitButton = By.res("android", "aerr_wait")

    /**
     * Answers "Wait" on any "isn't responding" dialog in front. A loaded CI
     * emulator can leave one open from boot, System UI's for example.
     */
    fun dismissNotResponding(device: UiDevice) {
        repeat(MAX_DIALOGS) {
            val wait = device.findObject(waitButton) ?: return
            wait.click()
            device.wait(Until.gone(waitButton), EmulatorTestSupport.TIMEOUT_MILLIS)
        }
    }

    /**
     * Grants another app, such as Google Maps, what it asks for on its first
     * launch, so its permission dialog does not hide the bubble.
     */
    fun grantFirstLaunchPermissions(packageName: String) {
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        for (permission in permissions) {
            // Fails quietly when the app does not request it. Reading to the end waits for the command.
            ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("pm grant $packageName $permission"),
            ).use { it.readBytes() }
        }
    }

    /**
     * Answers this app's runtime permission dialog, the notification request
     * (#64) among them, and returns false when no dialog came up in time. The
     * dialog belongs to `com.android.permissioncontroller`, or
     * `com.google.android.permissioncontroller` on images with Play services.
     * After a first refusal, Android shows "don't ask again" in place of "deny".
     */
    fun answerPermissionDialog(device: UiDevice, allow: Boolean): Boolean {
        val button = if (allow) allowButton else denyButton
        val found = device.wait(Until.findObject(button), EmulatorTestSupport.TIMEOUT_MILLIS) ?: return false
        found.click()
        device.wait(Until.gone(button), EmulatorTestSupport.TIMEOUT_MILLIS)
        return true
    }

    private val allowButton = By.res(Pattern.compile(".*permissioncontroller:id/permission_allow_button"))
    private val denyButton = By.res(
        Pattern.compile(".*permissioncontroller:id/permission_deny(_and_dont_ask_again)?_button"),
    )

    /** Several apps can stop responding at once on a slow boot. */
    private const val MAX_DIALOGS = 5
}
