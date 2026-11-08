package com.elotmanik.driverbreak.driver.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.search.Geo
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchLimits
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.driver.voice.VoiceInput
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

    /**
     * Permissions are needed. [requestShown] is true once the system dialog was launched.
     * [location] gates the search. [microphone] only lets the driver answer an offer
     * by voice: refusing it still starts the search, with the buttons as the answer.
     */
    data class AskingPermission(
        val requestShown: Boolean = false,
        val location: Boolean = true,
        val microphone: Boolean = false,
    ) : DriverHomeUiState

    data class Searching(val phase: SearchPhase = SearchPhase.FindingPosition) : DriverHomeUiState
}

/** What the search is doing while the driver is looking for food. */
sealed interface SearchPhase {
    data object FindingPosition : SearchPhase

    /** A position is in hand and the partner query is running. */
    data object Querying : SearchPhase

    /** The query succeeded and nobody is 200 to 500 meters away. */
    data object NoPartnerInRange : SearchPhase

    data class PartnerFound(val partner: PartnerMatch) : SearchPhase
}

/**
 * The driver's home: the "I'm looking for food" activation and the nearest
 * partner search.
 *
 * Location is collected only while the state is [DriverHomeUiState.Searching]
 * and the screen is observing [uiState]. Leaving the screen, stopping the
 * search or ending the session stops the location request. The position is
 * passed to the partner search and is not stored.
 */
class DriverHomeViewModel(
    private val locationTracker: LocationTracker,
    private val partnerSearchRepository: PartnerSearchRepository,
    private val voiceInput: VoiceInput,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DriverHomeUiState>(DriverHomeUiState.Idle())
    val uiState: StateFlow<DriverHomeUiState> = _uiState.asStateFlow()

    private var trackingJob: Job? = null
    private var searchJob: Job? = null
    private var searchGeneration = 0
    private var lastQueriedLatitude: Double? = null
    private var lastQueriedLongitude: Double? = null

    /** The microphone is asked at most once per session, so a refusal is not asked again on every tap. */
    private var microphoneAsked = false

    init {
        viewModelScope.launch {
            // Only the count is collected, so this does not count as an observer of the state.
            _uiState.subscriptionCount.collect { syncTracking() }
        }
    }

    fun onLookingForFood() {
        if (_uiState.value !is DriverHomeUiState.Idle) return
        val needsLocation = !locationTracker.hasPermission()
        val needsMicrophone = !microphoneAsked && voiceInput.shouldRequestMicrophone()
        setState(
            if (needsLocation || needsMicrophone) {
                DriverHomeUiState.AskingPermission(location = needsLocation, microphone = needsMicrophone)
            } else {
                DriverHomeUiState.Searching()
            },
        )
    }

    fun onPermissionRequestShown() {
        val state = _uiState.value as? DriverHomeUiState.AskingPermission ?: return
        if (state.microphone) microphoneAsked = true
        setState(state.copy(requestShown = true))
    }

    /** [granted] is the precise location result. The microphone result never gates the search. */
    fun onPermissionResult(granted: Boolean) {
        val state = _uiState.value as? DriverHomeUiState.AskingPermission ?: return
        val canSearch = !state.location || granted
        setState(if (canSearch) DriverHomeUiState.Searching() else permissionDenied())
    }

    fun onStopSearch() {
        setState(DriverHomeUiState.Idle())
    }

    private fun onLocation(update: LocationUpdate) {
        when (update) {
            is LocationUpdate.Position -> searchFrom(update.latitude, update.longitude)
            LocationUpdate.Unavailable -> setState(DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable))
            LocationUpdate.PermissionMissing -> setState(permissionDenied())
        }
    }

    private fun searchFrom(latitude: Double, longitude: Double) {
        val phase = (_uiState.value as? DriverHomeUiState.Searching)?.phase ?: return
        if (!movedEnough(latitude, longitude)) return
        lastQueriedLatitude = latitude
        lastQueriedLongitude = longitude
        val generation = ++searchGeneration
        searchJob?.cancel()
        // The first fix shows the spinner. A result already on screen stays
        // there until the next query finishes, so a 50 m move does not flicker.
        if (phase is SearchPhase.FindingPosition || phase is SearchPhase.Querying) {
            setState(DriverHomeUiState.Searching(SearchPhase.Querying))
        }
        searchJob = viewModelScope.launch {
            val outcome = partnerSearchRepository.findNearestPartner(latitude, longitude)
            publish(generation, outcome)
        }
    }

    private fun publish(generation: Int, outcome: Outcome<PartnerMatch?>) {
        if (generation != searchGeneration) return
        if (_uiState.value !is DriverHomeUiState.Searching) return
        when (outcome) {
            is Outcome.Success -> {
                val phase = outcome.value?.let(SearchPhase::PartnerFound) ?: SearchPhase.NoPartnerInRange
                setState(DriverHomeUiState.Searching(phase))
            }
            is Outcome.Failure -> {
                if (outcome.error == AppError.CANCELLED) return
                val message = outcome.error.messageRes() ?: R.string.error_unknown
                setState(DriverHomeUiState.Idle(errorRes = message))
            }
        }
    }

    private fun movedEnough(latitude: Double, longitude: Double): Boolean {
        val previousLatitude = lastQueriedLatitude ?: return true
        val previousLongitude = lastQueriedLongitude ?: return true
        val moved = Geo.distanceMeters(previousLatitude, previousLongitude, latitude, longitude)
        return moved >= PartnerSearchLimits.SEARCH_REQUERY_MOVEMENT_METERS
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
            abandonSearch()
        } else if (trackingJob?.isActive != true) {
            // A position from before the request started may be stale: the car has moved.
            abandonSearch()
            _uiState.value = DriverHomeUiState.Searching()
            // Lazy, so an update delivered right at the start can already cancel this job.
            val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
                locationTracker.updates().collect(::onLocation)
            }
            trackingJob = job
            job.start()
        }
    }

    /** Drops an in-flight query so its result cannot replace a newer state. */
    private fun abandonSearch() {
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        lastQueriedLatitude = null
        lastQueriedLongitude = null
    }

    private fun permissionDenied() = DriverHomeUiState.Idle(
        errorRes = R.string.error_location_permission,
        canOpenSettings = true,
    )

    companion object {
        val Factory = appViewModelFactory {
            DriverHomeViewModel(it.locationTracker, it.partnerSearchRepository, it.voiceInput)
        }
    }
}
