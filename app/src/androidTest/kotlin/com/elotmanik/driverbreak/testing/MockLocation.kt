package com.elotmanik.driverbreak.testing

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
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
        grantRuntimePermission(Manifest.permission.ACCESS_FINE_LOCATION)
        grantRuntimePermission(Manifest.permission.ACCESS_COARSE_LOCATION)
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
    fun send(
        latitude: Double = 48.85,
        longitude: Double = 2.35,
        speedMetersPerSecond: Float? = null,
    ) {
        client.setMockLocation(
            Location(LocationManager.GPS_PROVIDER).apply {
                this.latitude = latitude
                this.longitude = longitude
                accuracy = 5f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                if (speedMetersPerSecond != null) speed = speedMetersPerSecond
            },
        )
    }

    /**
     * [appInFront] false is for a test that has put another app in front: it does
     * not wait for this app to be resumed again after turning location off.
     */
    fun setLocationEnabled(enabled: Boolean, appInFront: Boolean = true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            shell("cmd location set-location-enabled $enabled")
            if (!enabled && appInFront) {
                dismissLocationOffWarning()
            }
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

    /**
     * Play services on API 37 can start [LocationOffWarning.ACTIVITY] after location
     * is turned off while this app holds a request. That activity pauses the screen
     * under test, and Compose then finds no resumed hierarchy. The shell user cannot
     * disable the component. Removing the warning's own task leaves location off.
     *
     * Returns once this app has stayed resumed with no warning task for
     * [STABLE_RESUMED_MILLIS], or fails when [EmulatorTestSupport.TIMEOUT_MILLIS] elapses.
     */
    private fun dismissLocationOffWarning() {
        val deadline = SystemClock.uptimeMillis() + EmulatorTestSupport.TIMEOUT_MILLIS
        var removedWarning = false
        var resumedSince: Long? = null
        var lastTop: String? = null
        while (SystemClock.uptimeMillis() < deadline) {
            val stackList = LocationOffWarning.requireStackList(shellOutput("am stack list"))
            val taskId = LocationOffWarning.warningRootTaskId(stackList, context.packageName)
            if (taskId != null) {
                val removed = shellOutput("am stack remove $taskId").trim()
                Log.i(TAG, "Removed LocationOffWarning root task $taskId: $removed")
                removedWarning = true
                resumedSince = null
                SystemClock.sleep(POLL_INTERVAL_MILLIS)
                continue
            }
            lastTop = LocationOffWarning.resumedLine(shellOutput("dumpsys activity activities"))
            if (LocationOffWarning.isAppResumed(lastTop, context.packageName)) {
                val now = SystemClock.uptimeMillis()
                val since = resumedSince ?: now.also { resumedSince = it }
                if (now - since >= STABLE_RESUMED_MILLIS) return
            } else {
                resumedSince = null
            }
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
        }
        val removed = if (removedWarning) " after removing its task" else ""
        error(
            "Timed out waiting for ${context.packageName} to stay resumed with no " +
                "${LocationOffWarning.ACTIVITY}$removed; " +
                "top=${lastTop ?: "(no resumed-activity line)"}",
        )
    }

    private fun shell(command: String) {
        shellOutput(command)
    }

    private fun shellOutput(command: String): String {
        // Reading to the end waits for the command to finish.
        return ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun <T> await(task: Task<T>) {
        Tasks.await(task, EmulatorTestSupport.TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }

    private companion object {
        const val TAG = "MockLocation"
        /** Quiet period with this app resumed and no warning task, so a late warning is still caught. */
        const val STABLE_RESUMED_MILLIS = 1_000L
        const val POLL_INTERVAL_MILLIS = 200L
    }
}
