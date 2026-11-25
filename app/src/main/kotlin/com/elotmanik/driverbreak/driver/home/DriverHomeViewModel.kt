package com.elotmanik.driverbreak.driver.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.CarMotion
import com.elotmanik.driverbreak.driver.bubble.OfferAnswer
import com.elotmanik.driverbreak.driver.bubble.OfferAnswerListener
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.bubble.toBubblePartner
import com.elotmanik.driverbreak.driver.location.ElapsedClock
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.NotificationPermission
import com.elotmanik.driverbreak.driver.location.PositionLimits
import com.elotmanik.driverbreak.driver.location.SearchForeground
import com.elotmanik.driverbreak.driver.navigation.NavigationDestination
import com.elotmanik.driverbreak.driver.navigation.NavigationHandoff
import com.elotmanik.driverbreak.driver.navigation.RouteStart
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchLimits
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.driver.voice.VoiceInput
import com.elotmanik.driverbreak.driver.voice.VoiceOffer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
     * [notifications] only shows the search notification on API 33 and up: refusing
     * it still starts the search, with the notification hidden.
     */
    data class AskingPermission(
        val requestShown: Boolean = false,
        val location: Boolean = true,
        val microphone: Boolean = false,
        val notifications: Boolean = false,
    ) : DriverHomeUiState

    /**
     * [hideApp] is true once the driver's activation started the search with the
     * bubble allowed (#78): the screen sends the app to the background, so only
     * the bubble shows the offer, then calls [DriverHomeViewModel.onAppHidden].
     */
    data class Searching(
        val phase: SearchPhase = SearchPhase.FindingPosition,
        val overlayGranted: Boolean = false,
        val hideApp: Boolean = false,
    ) : DriverHomeUiState
}

/** What the search is doing while the driver is looking for food. */
sealed interface SearchPhase {
    data object FindingPosition : SearchPhase

    /** A position is in hand and the partner query is running. */
    data object Querying : SearchPhase

    /** The query succeeded and nobody is 200 to 500 meters away. */
    data object NoPartnerInRange : SearchPhase

    /**
     * [offer] is what the voice prompt announces. It stays the same while the
     * same partner is found again a few meters on, so the announcement is not
     * restarted. Null once the driver declined it or let it expire: the partner
     * stays on screen but is not announced again during this search.
     */
    data class PartnerFound(
        val partner: PartnerMatch,
        val offer: VoiceOffer? = partner.toVoiceOffer(),
    ) : SearchPhase
}

fun PartnerMatch.toVoiceOffer() = VoiceOffer(
    restaurantId = id,
    name = name,
    distanceMeters = distanceMeters,
    parkingInfo = parkingInfo,
    offerText = offerText,
)

private fun PartnerMatch.toDestination() = NavigationDestination(name, latitude, longitude)

/**
 * The driver's home: the "I'm looking for food" activation, the nearest
 * partner search, and the hand-off to navigation once the driver accepts.
 *
 * Location is collected only while the state is [DriverHomeUiState.Searching],
 * which only the driver's activation enters. The activation also starts the
 * [SearchForeground] service, which keeps fixes coming while Waze or Google Maps
 * is in front. Without that service, location is collected only while the screen
 * is observing [uiState] or the bubble is allowed to draw over other apps. The
 * search ending in any way (stop, accepted offer, error, location turned off,
 * no fresh position) or the session ending stops the location request and the
 * service. The position is passed to the partner search and is not
 * stored. Speed is used only to decide whether the bubble shows offer details.
 *
 * A position older than [PositionLimits.maxPositionAgeMillis] is not used: the
 * search goes back to finding the position, and a short signal loss such as a
 * tunnel resumes it when positions return. With no fresh position for
 * [PositionLimits.noFreshPositionTimeoutMillis], the search ends with a message.
 */
class DriverHomeViewModel(
    private val locationTracker: LocationTracker,
    private val partnerSearchRepository: PartnerSearchRepository,
    private val voiceInput: VoiceInput,
    private val overlayPermission: OverlayPermission = OverlayPermission.DENIED,
    private val bubbleOverlay: BubbleOverlay = BubbleOverlay.NONE,
    private val navigationHandoff: NavigationHandoff = NavigationHandoff.NONE,
    private val clock: ElapsedClock = ElapsedClock.SYSTEM,
    private val positionLimits: PositionLimits = PositionLimits(),
    private val searchForeground: SearchForeground = SearchForeground.NONE,
    private val notificationPermission: NotificationPermission = NotificationPermission.NOT_NEEDED,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DriverHomeUiState>(DriverHomeUiState.Idle())
    val uiState: StateFlow<DriverHomeUiState> = _uiState.asStateFlow()

    private val _announcedOffer = MutableStateFlow<VoiceOffer?>(null)

    /**
     * The offer the voice announces, or null. The same as the [SearchPhase.PartnerFound]
     * offer in [uiState], in its own flow so the voice can follow it while the app is
     * in the background (#78) without counting as the screen watching the search.
     */
    val announcedOffer: StateFlow<VoiceOffer?> = _announcedOffer.asStateFlow()

    /** Set when the driver's activation starts the search with the bubble allowed, until [onAppHidden]. */
    private var hidePending = false

    private var trackingJob: Job? = null
    private var searchJob: Job? = null
    private var freshnessJob: Job? = null

    /** When the newest position in use was fixed, so a late, older fix does not pull the limits earlier. */
    private var newestFixAt: Long? = null
    private var searchGeneration = 0
    private var lastQueriedLatitude: Double? = null
    private var lastQueriedLongitude: Double? = null
    private var carStopped = false
    private var answer: OfferAnswer? = null
    private var answeredPartnerId: String? = null

    /** The microphone is asked at most once per session, so a refusal is not asked again on every tap. */
    private var microphoneAsked = false

    /** Same for notifications, which only show the search notification on API 33 and up (#64). */
    private var notificationsAsked = false

    /** Partners the driver declined or let expire in this search, so they are not offered again. */
    private val answeredPartnerIds = mutableSetOf<String>()
    private var handoffJob: Job? = null

    /** True while [searchForeground] runs for this search, so it lasts without the screen. */
    private var searchKeptAlive = false

    /** One instance, so [onCleared] can tell this listener from a newer ViewModel's. */
    private val answers = OfferAnswerListener { accepted -> onOfferAnswer(accepted) }

    init {
        bubbleOverlay.setAnswerListener(answers)
        viewModelScope.launch {
            // Only the count is collected, so this does not count as an observer of the state.
            _uiState.subscriptionCount.collect { syncTracking() }
        }
        viewModelScope.launch {
            bubbleOverlay.permissionLost.collect { refreshOverlayPermission() }
        }
    }

    override fun onCleared() {
        if (searchKeptAlive) searchForeground.stop(this)
        searchKeptAlive = false
        bubbleOverlay.release(answers)
        super.onCleared()
    }

    fun onLookingForFood() {
        if (_uiState.value !is DriverHomeUiState.Idle) return
        answeredPartnerIds.clear()
        val needsLocation = !locationTracker.hasPermission()
        val needsMicrophone = !microphoneAsked && voiceInput.shouldRequestMicrophone()
        val needsNotifications = !notificationsAsked && notificationPermission.shouldRequest()
        setState(
            if (needsLocation || needsMicrophone || needsNotifications) {
                DriverHomeUiState.AskingPermission(
                    location = needsLocation,
                    microphone = needsMicrophone,
                    notifications = needsNotifications,
                )
            } else {
                startedSearch()
            },
        )
    }

    fun onPermissionRequestShown() {
        val state = _uiState.value as? DriverHomeUiState.AskingPermission ?: return
        if (state.microphone) microphoneAsked = true
        if (state.notifications) notificationsAsked = true
        setState(state.copy(requestShown = true))
    }

    /** [granted] is the precise location result. The microphone and notification results never gate the search. */
    fun onPermissionResult(granted: Boolean) {
        val state = _uiState.value as? DriverHomeUiState.AskingPermission ?: return
        val canSearch = !state.location || granted
        setState(if (canSearch) startedSearch() else permissionDenied())
    }

    /** The screen sent the app to the background, so it is not sent there again during this search. */
    fun onAppHidden() {
        hidePending = false
        val searching = _uiState.value as? DriverHomeUiState.Searching ?: return
        if (searching.hideApp) emit(searching.copy(hideApp = false))
    }

    fun onStopSearch() {
        setState(DriverHomeUiState.Idle())
    }

    /** Called when the driver returns from the system overlay screen, and on resume. */
    fun refreshOverlayPermission() {
        val searching = _uiState.value as? DriverHomeUiState.Searching ?: return
        val granted = overlayPermission.canDrawOverlays()
        if (searching.overlayGranted == granted) {
            publishBubble()
            return
        }
        setState(searching.copy(overlayGranted = granted))
    }

    /** ✓ or ✗ on the bubble, for the partner it shows. Same outcome as the voice prompt. */
    fun onOfferAnswer(accepted: Boolean) {
        val partner = currentPartner() ?: return
        if (answeredPartnerId == partner.id && answer != null) return
        if (accepted) accept(partner) else silence(partner.id)
    }

    /**
     * The driver said "oui" or tapped ✓ on the prompt. Ends the search, which
     * stops the location request and removes the bubble, and starts the route
     * in the navigation app.
     */
    fun onOfferAccepted(offer: VoiceOffer) {
        val partner = currentPartner()?.takeIf { it.id == offer.restaurantId } ?: return
        accept(partner)
    }

    /** The driver said "non" or tapped ✗ on the prompt. The partner stays on screen, silent. */
    fun onOfferDeclined(offer: VoiceOffer) = silence(offer.restaurantId)

    /** Nobody answered in time. The partner stays on screen, silent. */
    fun onOfferDismissed(offer: VoiceOffer) = silence(offer.restaurantId)

    /** The voice prompt and the bubble both end up here, so a route starts once. */
    private fun accept(partner: PartnerMatch) {
        if (handoffJob?.isActive == true) return
        val searchEnded = DriverHomeUiState.Idle()
        setState(searchEnded)
        handoffJob = viewModelScope.launch {
            val errorRes = when (navigationHandoff.startRoute(partner.toDestination())) {
                RouteStart.STARTED -> null
                RouteStart.NO_NAVIGATION_APP -> R.string.error_no_navigation_app
                // The idle home shows the picker right under this message.
                RouteStart.NO_CHOICE -> R.string.error_navigation_app_not_chosen
            }
            // Only if the driver has not started something else meanwhile.
            if (errorRes != null && _uiState.value === searchEnded) {
                setState(DriverHomeUiState.Idle(errorRes = errorRes))
            }
        }
    }

    /** Declined or expired: the prompt goes quiet and the bubble hides its buttons and details. */
    private fun silence(partnerId: String) {
        answeredPartnerIds += partnerId
        val searching = _uiState.value as? DriverHomeUiState.Searching ?: return
        val found = searching.phase as? SearchPhase.PartnerFound ?: return
        if (found.partner.id != partnerId) return
        answeredPartnerId = partnerId
        answer = OfferAnswer.Declined
        setState(searching.copy(phase = found.copy(offer = null)))
    }

    private fun onLocation(update: LocationUpdate) {
        when (update) {
            is LocationUpdate.Position -> {
                val now = clock.elapsedMillis()
                val fixedAt = update.fixedAtElapsedMillis ?: now
                // A cached fix from before the car moved on: wait for a fresh one.
                if (now - fixedAt >= positionLimits.maxPositionAgeMillis) return
                // Delivered out of order, behind the position already in use.
                if (newestFixAt?.let { fixedAt < it } == true) return
                newestFixAt = fixedAt
                watchFreshness(fixedAt, hasPosition = true)
                val stopped = CarMotion.isStopped(update.speedMetersPerSecond)
                val motionChanged = stopped != carStopped
                carStopped = stopped
                if (motionChanged) publishBubble()
                searchFrom(update.latitude, update.longitude)
            }
            LocationUpdate.Unavailable -> setState(DriverHomeUiState.Idle(errorRes = R.string.error_location_unavailable))
            LocationUpdate.PermissionMissing -> setState(permissionDenied())
        }
    }

    /**
     * Counts from [since], the last fresh fix or the start of the location
     * request. Each fresh position restarts it, so a short signal loss only
     * shows "finding your position" until positions return.
     */
    private fun watchFreshness(since: Long, hasPosition: Boolean) {
        freshnessJob?.cancel()
        freshnessJob = viewModelScope.launch {
            if (hasPosition) {
                delay(since + positionLimits.maxPositionAgeMillis - clock.elapsedMillis())
                forgetStalePosition()
            }
            delay(since + positionLimits.noFreshPositionTimeoutMillis - clock.elapsedMillis())
            if (_uiState.value is DriverHomeUiState.Searching) {
                setState(DriverHomeUiState.Idle(errorRes = R.string.error_position_timeout))
            }
        }
    }

    /** The last position is too old to search from: back to finding the position. */
    private fun forgetStalePosition() {
        val searching = _uiState.value as? DriverHomeUiState.Searching ?: return
        if (searching.phase is SearchPhase.FindingPosition) return
        // Also forgets the last queried position, so the next fix queries again even if the car did not move.
        abandonSearch()
        setState(searching.copy(phase = SearchPhase.FindingPosition))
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
            setState(currentSearching(SearchPhase.Querying))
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
                val found = outcome.value
                if (found != null && found.id != answeredPartnerId) {
                    answeredPartnerId = null
                    answer = null
                }
                val phase = found?.let { SearchPhase.PartnerFound(it, offerFor(it)) } ?: SearchPhase.NoPartnerInRange
                setState(currentSearching(phase))
            }
            is Outcome.Failure -> {
                if (outcome.error == AppError.CANCELLED) return
                val message = outcome.error.messageRes() ?: R.string.error_unknown
                setState(DriverHomeUiState.Idle(errorRes = message))
            }
        }
    }

    private fun offerFor(partner: PartnerMatch): VoiceOffer? {
        if (partner.id in answeredPartnerIds) return null
        val announced = ((_uiState.value as? DriverHomeUiState.Searching)?.phase as? SearchPhase.PartnerFound)?.offer
        return if (announced?.restaurantId == partner.id) announced else partner.toVoiceOffer()
    }

    private fun movedEnough(latitude: Double, longitude: Double): Boolean {
        val previousLatitude = lastQueriedLatitude ?: return true
        val previousLongitude = lastQueriedLongitude ?: return true
        val moved = Geo.distanceMeters(previousLatitude, previousLongitude, latitude, longitude)
        return moved >= PartnerSearchLimits.SEARCH_REQUERY_MOVEMENT_METERS
    }

    private fun setState(state: DriverHomeUiState) {
        emit(state)
        syncTracking()
    }

    private fun emit(state: DriverHomeUiState) {
        if (state !is DriverHomeUiState.Searching) hidePending = false
        _uiState.value = state
        _announcedOffer.value = ((state as? DriverHomeUiState.Searching)?.phase as? SearchPhase.PartnerFound)?.offer
    }

    /**
     * The search the driver's activation starts, once no permission dialog is left
     * to show. With the bubble allowed, the app hides so only the bubble shows the
     * offer (#78). Without it, the screen stays: it is the only place for the ✓ and ✗
     * buttons and for allowing the bubble.
     */
    private fun startedSearch(): DriverHomeUiState.Searching {
        hidePending = overlayPermission.canDrawOverlays()
        return currentSearching(SearchPhase.FindingPosition)
    }

    /**
     * One location request while a search is on and something still needs it:
     * the foreground service, the driver home on screen, or the bubble over
     * another app.
     */
    private fun syncTracking() {
        val searching = _uiState.value is DriverHomeUiState.Searching
        val screenWatching = _uiState.subscriptionCount.value > 0
        syncSearchForeground(searching, screenWatching)
        val shouldTrack = searching && (screenWatching || searchKeptAlive || bubbleKeepsSearchAlive())
        if (!shouldTrack) {
            trackingJob?.cancel()
            trackingJob = null
            freshnessJob?.cancel()
            freshnessJob = null
            abandonSearch()
        } else if (trackingJob?.isActive != true) {
            // A position from before the request started may be stale: the car has moved.
            abandonSearch()
            emit(currentSearching(SearchPhase.FindingPosition))
            // Before the start, so an update that ends the search right away also cancels it.
            watchFreshness(clock.elapsedMillis(), hasPosition = false)
            // Lazy, so an update delivered right at the start can already cancel this job.
            val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
                locationTracker.updates().collect(::onLocation)
            }
            trackingJob = job
            job.start()
        }
        publishBubble()
    }

    /**
     * Starts the service when the activated search starts, on screen: Android
     * refuses a location service started from the background. If it refused
     * anyway, the next time the screen shows the search tries again. Any end of
     * the search stops it, which removes its notification.
     */
    private fun syncSearchForeground(searching: Boolean, screenWatching: Boolean) {
        if (!searching) {
            if (searchKeptAlive) searchForeground.stop(this)
            searchKeptAlive = false
        } else if (!searchKeptAlive && screenWatching) {
            searchKeptAlive = searchForeground.start(this)
        }
    }

    /** Without the service, the bubble keeps the search running once the driver opens a navigation app. */
    private fun bubbleKeepsSearchAlive(): Boolean =
        (_uiState.value as? DriverHomeUiState.Searching)?.overlayGranted == true

    private fun currentSearching(phase: SearchPhase) = DriverHomeUiState.Searching(
        phase = phase,
        overlayGranted = overlayPermission.canDrawOverlays(),
        hideApp = hidePending,
    )

    private fun currentPartner(): PartnerMatch? =
        ((_uiState.value as? DriverHomeUiState.Searching)?.phase as? SearchPhase.PartnerFound)?.partner

    private fun publishBubble() {
        val searching = _uiState.value as? DriverHomeUiState.Searching
        val partner = (searching?.phase as? SearchPhase.PartnerFound)?.partner
        if (searching == null || !searching.overlayGranted) {
            bubbleOverlay.update(BubbleModel.inactive())
            return
        }
        if (partner != null && partner.id != answeredPartnerId) {
            // A partner declined earlier in this search comes back silent, as on the prompt.
            val declinedBefore = partner.id in answeredPartnerIds
            answeredPartnerId = if (declinedBefore) partner.id else null
            answer = if (declinedBefore) OfferAnswer.Declined else null
        }
        bubbleOverlay.update(
            BubbleModel(
                active = true,
                partner = partner?.toBubblePartner(),
                carStopped = carStopped,
                answer = if (partner == null) null else answer,
                driverHomeVisible = _uiState.subscriptionCount.value > 0,
            ),
        )
    }

    /** Drops an in-flight query so its result cannot replace a newer state. */
    private fun abandonSearch() {
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        lastQueriedLatitude = null
        lastQueriedLongitude = null
        newestFixAt = null
        carStopped = false
        answer = null
        answeredPartnerId = null
    }

    private fun permissionDenied() = DriverHomeUiState.Idle(
        errorRes = R.string.error_location_permission,
        canOpenSettings = true,
    )

    companion object {
        val Factory = appViewModelFactory {
            DriverHomeViewModel(
                it.locationTracker,
                it.partnerSearchRepository,
                it.voiceInput,
                it.overlayPermission,
                it.bubbleOverlay,
                it.navigationHandoff,
                searchForeground = it.searchLocation,
                notificationPermission = it.notificationPermission,
            )
        }
    }
}
