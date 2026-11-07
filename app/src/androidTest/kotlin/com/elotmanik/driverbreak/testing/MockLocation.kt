package com.elotmanik.driverbreak.testing

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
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
     * Turning location back on reaches the fused provider asynchronously. A
     * request made before it is back gets no positions, as seen in CI on API 34
     * right after a test turned location off and on. Waits until a mock
     * position is accepted.
     */
    fun awaitProviderAcceptsPositions() {
        EmulatorTestSupport.waitFor("the fused provider to accept mock positions") {
            send()
            Tasks.await(client.lastLocation, EmulatorTestSupport.TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) != null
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
}
