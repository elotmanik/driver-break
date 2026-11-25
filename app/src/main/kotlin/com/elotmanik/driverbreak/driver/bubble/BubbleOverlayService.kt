package com.elotmanik.driverbreak.driver.bubble

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.driver.location.SearchLocationService
import com.elotmanik.driverbreak.driver.location.SearchNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the bubble on screen while the driver is in another app.
 * The service is `specialUse`, the overlay. The search's fixes are kept coming by
 * [SearchLocationService], which runs for the whole search, bubble or not. This
 * service does not read location. It shares that service's notification.
 * It stops when the search ends. It does not restart after process death.
 */
class BubbleOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var window: BubbleWindow? = null
    private var session: BubbleSession? = null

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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.onScreenChanged()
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
        // The search's notification: the driver sees one, whichever service is up.
        val notification = SearchNotification.build(this)
        // specialUse: the overlay window. That type exists from API 34. Location
        // is kept in use by SearchLocationService, not by this service.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(SearchNotification.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(SearchNotification.ID, notification)
        }
    }
}
