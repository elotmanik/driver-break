package com.elotmanik.driverbreak.driver.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** [LocationTracker] backed by the Google Play services fused location provider. */
class FusedLocationTracker(context: Context) : LocationTracker {
    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun updates(): Flow<LocationUpdate> = flow {
        when {
            !hasPermission() -> emit(LocationUpdate.PermissionMissing)
            !isLocationEnabled() -> emit(LocationUpdate.Unavailable)
            else -> emitAll(deviceUpdates())
        }
    }

    private fun isLocationEnabled(): Boolean {
        val manager = ContextCompat.getSystemService(appContext, LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    @SuppressLint("MissingPermission") // updates() checks the permission first.
    private fun deviceUpdates(): Flow<LocationUpdate> = callbackFlow {
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                trySend(LocationUpdate.Position(location.latitude, location.longitude))
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MILLIS).build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { trySend(LocationUpdate.Unavailable) }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    private companion object {
        const val UPDATE_INTERVAL_MILLIS = 10_000L
    }
}
