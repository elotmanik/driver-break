package com.elotmanik.driverbreak.testing

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.Build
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
    private var started = false

    fun start() {
        grant(Manifest.permission.ACCESS_FINE_LOCATION)
        grant(Manifest.permission.ACCESS_COARSE_LOCATION)
        setLocationEnabled(true)
        shell("appops set ${context.packageName} android:mock_location allow")
        await(client.setMockMode(true))
        started = true
    }

    fun stop() {
        // tearDown also runs when setUp skipped the test or failed before mock mode.
        if (!started) return
        setLocationEnabled(true)
        await(client.setMockMode(false))
        started = false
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            shell("cmd location set-location-enabled $enabled")
            return
        }
        // API 26–28 have no `cmd location` shell command. The location service
        // broadcasts MODE_CHANGED when a provider is actually enabled or disabled.
        // location_mode is written first so a build that reads the master switch
        // already agrees with the provider list when that broadcast arrives.
        // GPS only: high accuracy also turns on the network provider, and the
        // Play services build on API 26 then covers the app with a consent dialog.
        shell("settings put secure location_mode ${if (enabled) "1" else "0"}")
        shell("settings put secure location_providers_allowed ${if (enabled) "+gps" else "-gps"}")
        if (!enabled) {
            shell("settings put secure location_providers_allowed -network")
        }
    }

    private fun grant(permission: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        } else {
            // UiAutomation.grantRuntimePermission(String, String) was added in API 28.
            shell("pm grant ${context.packageName} $permission")
        }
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
