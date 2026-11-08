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
            if (!enabled) {
                // This returns only after Play services has had time to cover the
                // app, so the caller does not look at Compose while that screen is up.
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

    private fun grant(permission: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        } else {
            // UiAutomation.grantRuntimePermission(String, String) was added in API 28.
            shell("pm grant ${context.packageName} $permission")
        }
    }

    /**
     * Play services on API 37 starts [LOCATION_OFF_WARNING] when location is turned
     * off while this app holds a request. That activity pauses the screen under test.
     * Compose only sees a resumed hierarchy, so the next lookup throws
     * "No compose hierarchies found" even though the driver screen did load.
     * The warning is its own task. Removing that task leaves location off and
     * brings this app back. `pm disable-user` cannot change this component.
     */
    private fun dismissLocationOffWarning() {
        val deadline = SystemClock.uptimeMillis() + LOCATION_OFF_WARNING_WATCH_MILLIS
        var removedWarning = false
        while (SystemClock.uptimeMillis() < deadline) {
            val taskId = locationOffWarningTaskId(shellOutput("am stack list"))
            if (taskId != null) {
                shell("am stack remove $taskId")
                removedWarning = true
            }
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
        }
        if (removedWarning) {
            waitUntilAppIsResumed()
        }
    }

    private fun locationOffWarningTaskId(stackList: String): String? {
        var rootTaskId: String? = null
        var includesWarning = false
        var includesApp = false
        fun matchingRoot(): String? {
            val taskId = if (includesWarning && !includesApp) rootTaskId else null
            rootTaskId = null
            includesWarning = false
            includesApp = false
            return taskId
        }
        for (line in stackList.lineSequence()) {
            val root = ROOT_TASK_ID.find(line)
            if (root != null) {
                val found = matchingRoot()
                if (found != null) return found
                rootTaskId = root.groupValues[1]
            } else if (rootTaskId != null) {
                if (line.contains(LOCATION_OFF_WARNING)) includesWarning = true
                if (line.contains(context.packageName)) includesApp = true
            }
        }
        return matchingRoot()
    }

    private fun waitUntilAppIsResumed() {
        val deadline = SystemClock.uptimeMillis() + EmulatorTestSupport.TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            val top = shellOutput("dumpsys activity activities")
                .lineSequence()
                .firstOrNull { it.contains("topResumedActivity=") }
            if (top != null && top.contains(context.packageName)) return
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
        }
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
        const val LOCATION_OFF_WARNING =
            "com.google.android.gms.location.settings.LocationOffWarningActivity"
        /** Long enough for the warning started by the location-off command to show up. */
        const val LOCATION_OFF_WARNING_WATCH_MILLIS = 2_000L
        const val POLL_INTERVAL_MILLIS = 100L
        val ROOT_TASK_ID = Regex("""RootTask id=(\d+)""")
    }
}
