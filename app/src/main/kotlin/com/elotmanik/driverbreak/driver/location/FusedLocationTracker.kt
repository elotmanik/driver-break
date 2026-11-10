package com.elotmanik.driverbreak.driver.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * [LocationTracker] backed by the Google Play services fused location provider.
 *
 * Losing the signal, in a tunnel for example, does not end the flow: updates
 * resume when the signal returns. `LocationAvailability` is deliberately not
 * used to end it, because Google documents it as a best guess that should not
 * be relied upon. Turning location off is read from the system setting instead.
 * A signal that never returns is handled by the search, which stops using a
 * position older than [PositionFreshness.MAX_POSITION_AGE_MILLIS].
 */
class FusedLocationTracker(context: Context) : LocationTracker {
    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Checked just before the request, which also handles a SecurityException.
    override fun updates(): Flow<LocationUpdate> = callbackFlow {
        // A terminal update ends the flow normally: an exception would fail the collector.
        fun finish(update: LocationUpdate) {
            trySend(update)
            close()
        }

        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                val speed = if (location.hasSpeed()) location.speed else null
                // 0 means the provider did not stamp the fix, not that it was fixed at boot.
                val fixedAt = location.elapsedRealtimeNanos.takeIf { it > 0 }?.div(NANOS_PER_MILLI)
                trySend(LocationUpdate.Position(location.latitude, location.longitude, speed, fixedAt))
            }
        }
        val modeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!isLocationEnabled()) finish(LocationUpdate.Unavailable)
            }
        }
        // Registered before the check below, so a change between the two is not missed.
        ContextCompat.registerReceiver(
            appContext,
            modeReceiver,
            IntentFilter(LocationManager.MODE_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        when {
            !hasPermission() -> finish(LocationUpdate.PermissionMissing)
            !isLocationEnabled() -> finish(LocationUpdate.Unavailable)
            else -> try {
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MILLIS).build()
                client.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
                    .addOnFailureListener { error ->
                        finish(
                            if (error is SecurityException) {
                                LocationUpdate.PermissionMissing
                            } else {
                                LocationUpdate.Unavailable
                            },
                        )
                    }
            } catch (_: SecurityException) {
                finish(LocationUpdate.PermissionMissing)
            }
        }

        awaitClose {
            appContext.unregisterReceiver(modeReceiver)
            client.removeLocationUpdates(locationCallback)
        }
    }

    private fun isLocationEnabled(): Boolean {
        val manager = ContextCompat.getSystemService(appContext, LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    private companion object {
        const val UPDATE_INTERVAL_MILLIS = 10_000L
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
