package com.elotmanik.driverbreak.driver.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform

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

    private val phase = MutableStateFlow<DriverHomeUiState>(DriverHomeUiState.Idle())

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<DriverHomeUiState> = phase
        .flatMapLatest { current ->
            if (current is DriverHomeUiState.Searching) tracking() else flowOf(current)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), DriverHomeUiState.Idle())

    fun onLookingForFood() {
        if (phase.value !is DriverHomeUiState.Idle) return
        phase.value = if (locationTracker.hasPermission()) {
            DriverHomeUiState.Searching()
        } else {
            DriverHomeUiState.AskingPermission()
        }
    }

    fun onPermissionRequestShown() {
        if (phase.value is DriverHomeUiState.AskingPermission) {
            phase.value = DriverHomeUiState.AskingPermission(requestShown = true)
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (phase.value !is DriverHomeUiState.AskingPermission) return
        phase.value = if (granted) DriverHomeUiState.Searching() else permissionDenied()
    }

    fun onStopSearch() {
        phase.value = DriverHomeUiState.Idle()
    }

    private fun tracking(): Flow<DriverHomeUiState> = locationTracker.updates()
        .transform { update ->
            when (update) {
                is LocationUpdate.Position -> emit(DriverHomeUiState.Searching(hasPosition = true))
                LocationUpdate.Unavailable ->
                    phase.value = DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable)
                LocationUpdate.PermissionMissing -> phase.value = permissionDenied()
            }
        }
        .onStart { emit(DriverHomeUiState.Searching()) }

    private fun permissionDenied() = DriverHomeUiState.Idle(
        errorRes = R.string.error_location_permission,
        canOpenSettings = true,
    )

    companion object {
        val Factory = appViewModelFactory { DriverHomeViewModel(it.locationTracker) }
    }
}
