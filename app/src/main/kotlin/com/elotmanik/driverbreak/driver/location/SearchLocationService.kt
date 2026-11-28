package com.elotmanik.driverbreak.driver.location

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.elotmanik.driverbreak.DriverBreakApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.FileDescriptor
import java.io.PrintWriter

/**
 * The foreground service of type `location` that keeps an activated search
 * receiving fixes while Waze, Google Maps or any other app is in front.
 * When the driver has allowed the microphone, it is also type `microphone`,
 * which is meant to keep a spoken "oui" or "non" available after the app hides
 * (#89). That spoken answer, on a real phone, is pending and not done.
 *
 * It is started only by the driver's activation, through [ForegroundSearchLocation],
 * while the app is in front, and stops, removing its notification, as soon as
 * the search ends. It does not read location or open the microphone itself:
 * [FusedLocationTracker] keeps its own request, and the speech recognizer runs
 * only while an offer waits for an answer. It does not restart after process death.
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

    /**
     * `appliedForegroundType` is what Android kept from the last startForeground.
     * The running-service list does not include the type, so tests read this line
     * from `dumpsys activity service`.
     */
    override fun dump(fd: FileDescriptor?, writer: PrintWriter?, args: Array<out String>?) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) foregroundServiceType else 0
        writer?.println("appliedForegroundType=$type")
    }

    private fun stopWithNotification() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        // A start delivered after the one seen last keeps the service, and its
        // onStartCommand checks the search again.
        stopSelfResult(lastStartId)
    }

    /**
     * On API 34+ startForeground throws SecurityException without the location
     * permission, or for the microphone type without RECORD_AUDIO. Location is not
     * caught: the search starts only with that permission, and revoking it kills
     * the process. The microphone type is left out when RECORD_AUDIO is missing,
     * so a refusal cannot stop the search. Catching either failure would not help:
     * a service started with startForegroundService that stops before startForeground
     * makes Android crash the app anyway.
     */
    private fun startAsForeground() {
        val notification = SearchNotification.build(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                SearchNotification.ID,
                notification,
                searchForegroundServiceType(Build.VERSION.SDK_INT, recordAudioGranted()),
            )
        } else {
            startForeground(SearchNotification.ID, notification)
        }
    }

    private fun recordAudioGranted(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
}

/**
 * Types passed to [Service.startForeground].
 *
 * The microphone type exists from API 30 and is added only when [recordAudioGranted]
 * is true. On API 34 and above, startForeground throws [SecurityException] for that
 * type without `RECORD_AUDIO`, which would stop the search. Below API 29 there is
 * no typed startForeground, so this returns 0.
 *
 * The microphone type stays for the whole search, not only while an offer is
 * listening. The app hides as soon as the search starts, and Android only allows
 * adding that type while the app is in front. The recognizer still opens the
 * microphone only while an offer waits for an answer. The type does not record
 * by itself.
 */
internal fun searchForegroundServiceType(sdkInt: Int, recordAudioGranted: Boolean): Int {
    if (sdkInt < Build.VERSION_CODES.Q) return 0
    val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    if (sdkInt < Build.VERSION_CODES.R || !recordAudioGranted) return location
    return location or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
}
