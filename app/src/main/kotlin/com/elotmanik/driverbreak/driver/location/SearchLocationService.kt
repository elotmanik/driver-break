package com.elotmanik.driverbreak.driver.location

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.elotmanik.driverbreak.DriverBreakApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The foreground service of type `location` that keeps an activated search
 * receiving fixes while Waze, Google Maps or any other app is in front.
 *
 * It is started only by the driver's activation, through [ForegroundSearchLocation],
 * and stops, removing its notification, as soon as the search ends. It does not
 * read location itself: [FusedLocationTracker] keeps its own request, which this
 * service keeps "in use". It does not restart after process death.
 */
class SearchLocationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Always first: a search that already ended still needs startForeground before stopping.
        startAsForeground()
        val search = (application as DriverBreakApplication).container.searchLocation
        scope.launch {
            search.active.collect { active -> if (!active) stopWithNotification() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        startAsForeground()
        val search = (application as DriverBreakApplication).container.searchLocation
        if (!search.active.value) stopWithNotification()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun stopWithNotification() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        // A start delivered after the one seen last keeps the service, and its
        // onStartCommand checks the search again.
        stopSelfResult(lastStartId)
    }

    /**
     * On API 34+ startForeground throws SecurityException without the location
     * permission. That is not caught: the search starts only with the permission,
     * and revoking it kills the process. Catching it would not help either, since a
     * service started with startForegroundService that stops before startForeground
     * makes Android crash the app anyway.
     */
    private fun startAsForeground() {
        val notification = SearchNotification.build(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(SearchNotification.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(SearchNotification.ID, notification)
        }
    }
}
