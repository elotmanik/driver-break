package com.elotmanik.driverbreak.testing

import android.Manifest
import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Puts the real fused location provider in mock mode, with location turned on. */
class MockLocation {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val client = LocationServices.getFusedLocationProviderClient(context)

    fun start() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        setLocationEnabled(true)
        shell("appops set ${context.packageName} android:mock_location allow")
        await(client.setMockMode(true))
        awaitProviderAcceptsPositions()
    }

    /**
     * Turning location back on reaches the fused provider asynchronously, and on
     * older Play services (CI, API 34) a request registered too early gets no
     * positions. Waits until a real request receives a mock position, and
     * registers it again on each attempt so that early request is not kept.
     */
    fun awaitProviderAcceptsPositions() {
        EmulatorTestSupport.waitFor("the fused provider to deliver mock positions") { probeDelivers() }
    }

    @SuppressLint("MissingPermission") // start() grants the permission.
    private fun probeDelivers(): Boolean {
        val delivered = CountDownLatch(1)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                delivered.countDown()
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, PROBE_INTERVAL_MILLIS).build()
        // Registered on the main thread, as the app does: on CI (Play services 23.18)
        // requests registered from a background thread never received mock positions.
        lateinit var registration: Task<Void>
        instrumentation.runOnMainSync {
            registration = client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }
        await(registration)
        try {
            repeat(PROBE_SENDS) {
                send()
                if (delivered.await(PROBE_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)) return true
            }
            return false
        } finally {
            await(client.removeLocationUpdates(callback))
        }
    }

    fun stop() {
        setLocationEnabled(true)
        await(client.setMockMode(false))
    }

    /** Sends one position. The provider may not be listening yet, so callers repeat it. */
    fun send() {
        client.setMockLocation(
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 48.85
                longitude = 2.35
                accuracy = 5f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }

    fun setLocationEnabled(enabled: Boolean) {
        shell("cmd location set-location-enabled $enabled")
    }

    private fun shell(command: String) {
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
    }

    private fun <T> await(task: Task<T>) {
        Tasks.await(task, EmulatorTestSupport.TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }

    private companion object {
        const val PROBE_INTERVAL_MILLIS = 200L
        const val PROBE_SENDS = 10
    }
}
