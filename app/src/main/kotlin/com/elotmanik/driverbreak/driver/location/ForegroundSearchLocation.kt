package com.elotmanik.driverbreak.driver.location

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * Starts [SearchLocationService] when a search starts. Stopping only turns
 * [active] off: the service stops itself once it sees that, after it has called
 * startForeground. Stopping it from here could race that call and crash the app.
 */
class ForegroundSearchLocation(context: Context) : SearchForeground {
    private val appContext = context.applicationContext
    private val owner = AtomicReference<Any?>(null)
    private val _active = MutableStateFlow(false)

    /** True while a search needs the service. [SearchLocationService] stops when it turns false. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    override fun start(owner: Any): Boolean {
        val previous = this.owner.getAndSet(owner)
        // The service is already up for a search this owner takes over.
        if (previous != null && _active.value) return true
        // Before the start, so the service sees the search as active from onCreate.
        _active.value = true
        return try {
            ContextCompat.startForegroundService(appContext, Intent(appContext, SearchLocationService::class.java))
            true
        } catch (refused: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException on API 31+, or a background
            // start on API 26+. Nothing was started, so there is nothing to stop.
            // A missing location permission is not thrown here but by startForeground
            // in the service, and cannot happen there: the search only starts once
            // the permission is granted, and revoking a runtime permission kills the
            // process, which ends the search and the service with it.
            if (this.owner.compareAndSet(owner, null)) _active.value = false
            false
        }
    }

    override fun stop(owner: Any) {
        if (this.owner.compareAndSet(owner, null)) _active.value = false
    }
}
