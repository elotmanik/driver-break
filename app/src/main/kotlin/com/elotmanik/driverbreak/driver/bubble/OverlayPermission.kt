package com.elotmanik.driverbreak.driver.bubble

import android.content.Context
import android.provider.Settings

/** Whether the driver has allowed the bubble to draw over other apps. */
fun interface OverlayPermission {
    fun canDrawOverlays(): Boolean

    companion object {
        val DENIED: OverlayPermission = OverlayPermission { false }
    }
}

class SettingsOverlayPermission(context: Context) : OverlayPermission {
    private val appContext = context.applicationContext

    override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(appContext)
}
