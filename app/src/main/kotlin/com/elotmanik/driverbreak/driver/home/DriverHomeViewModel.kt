package com.elotmanik.driverbreak.driver.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface DriverHomeUiState {
    data class Idle(
        @param:StringRes val errorRes: Int? = null,
        val canOpenSettings: Boolean = false,
    ) : DriverHomeUiState

    /** The permission is needed. [requestShown] is true once the system dialog was launched. */
    data class AskingPermission(val requestShown: Boolean = false) : DriverHomeUiState

    data class Searching(val hasPosition: Boolean = false) : DriverHomeUiState
}

/**
 * The driver's home: the "I'm looking for food" activation.
 *
 * Location is collected only while the state is [DriverHomeUiState.Searching]
 * and the screen is observing [uiState]. Leaving the screen, stopping the
 * search or ending the session stops the location request.
 */
class DriverHomeViewModel(private val locationTracker: LocationTracker) : ViewModel() {

    private val _uiState = MutableStateFlow<DriverHomeUiState>(DriverHomeUiState.Idle())
    val uiState: StateFlow<DriverHomeUiState> = _uiState.asStateFlow()

    private var trackingJob: Job? = null

    init {
        viewModelScope.launch {
            // Only the count is collected, so this does not count as an observer of the state.
            _uiState.subscriptionCount.collect { syncTracking() }
        }
    }

    fun onLookingForFood() {
        if (_uiState.value !is DriverHomeUiState.Idle) return
        setState(
            if (locationTracker.hasPermission()) {
                DriverHomeUiState.Searching()
            } else {
                DriverHomeUiState.AskingPermission()
            },
        )
    }

    fun onPermissionRequestShown() {
        if (_uiState.value is DriverHomeUiState.AskingPermission) {
            setState(DriverHomeUiState.AskingPermission(requestShown = true))
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (_uiState.value !is DriverHomeUiState.AskingPermission) return
        setState(if (granted) DriverHomeUiState.Searching() else permissionDenied())
    }

    fun onStopSearch() {
        setState(DriverHomeUiState.Idle())
    }

    private fun onLocation(update: LocationUpdate) {
        setState(
            when (update) {
                is LocationUpdate.Position -> DriverHomeUiState.Searching(hasPosition = true)
                LocationUpdate.Unavailable -> DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable)
                LocationUpdate.PermissionMissing -> permissionDenied()
            },
        )
    }

    private fun setState(state: DriverHomeUiState) {
        _uiState.value = state
        syncTracking()
    }

    /** Runs one location request exactly while a search is on and the screen observes it. */
    private fun syncTracking() {
        val shouldTrack = _uiState.value is DriverHomeUiState.Searching && _uiState.subscriptionCount.value > 0
        if (!shouldTrack) {
            trackingJob?.cancel()
            trackingJob = null
        } else if (trackingJob?.isActive != true) {
            // A position from before the request started may be stale: the car has moved.
            _uiState.value = DriverHomeUiState.Searching()
            // Lazy, so an update delivered right at the start can already cancel this job.
            val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
                locationTracker.updates().collect(::onLocation)
            }
            trackingJob = job
            job.start()
        }
    }

    private fun permissionDenied() = DriverHomeUiState.Idle(
        errorRes = R.string.error_location_permission,
        canOpenSettings = true,
    )

    companion object {
        val Factory = appViewModelFactory { DriverHomeViewModel(it.locationTracker) }
    }
}
