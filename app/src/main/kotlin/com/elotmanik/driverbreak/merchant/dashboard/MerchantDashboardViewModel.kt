package com.elotmanik.driverbreak.merchant.dashboard

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface VisitCountUi {
    data object Loading : VisitCountUi

    data class Ready(val count: Long) : VisitCountUi

    data class Failed(@param:StringRes val errorRes: Int) : VisitCountUi
}

/** One restaurant on the merchant dashboard. */
data class MerchantRestaurantCard(
    val id: String,
    val name: String,
    val validated: Boolean,
    val offerActive: Boolean,
    val savedOfferText: String,
    val draftOfferText: String,
    val isSaving: Boolean,
    val visitCount: VisitCountUi,
) {
    val offerTextChanged: Boolean get() = draftOfferText.trim() != savedOfferText
}

sealed interface MerchantDashboardUiState {
    data object Loading : MerchantDashboardUiState

    /** Signed-in merchant with no restaurant yet. Creating one is feature #9. */
    data object NoRestaurant : MerchantDashboardUiState

    data class Failed(@param:StringRes val errorRes: Int) : MerchantDashboardUiState

    data class Ready(
        val restaurants: List<MerchantRestaurantCard>,
        @param:StringRes val errorRes: Int? = null,
    ) : MerchantDashboardUiState
}

/**
 * Today's offer for the merchant's restaurants: on or off, the offer line,
 * and how many visits the scan function has recorded.
 */
class MerchantDashboardViewModel(
    private val authRepository: AuthRepository,
    private val repository: MerchantDashboardRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<MerchantDashboardUiState>(MerchantDashboardUiState.Loading)
    val uiState: StateFlow<MerchantDashboardUiState> = _uiState.asStateFlow()

    private val retries = MutableStateFlow(0)

    private var phase = Phase.LOADING
    private var serverRestaurants: List<Restaurant> = emptyList()
    private var bannerError: Int? = null
    private var failureError: Int? = null

    private val drafts = mutableMapOf<String, String>()
    private val savedText = mutableMapOf<String, String>()
    private val activeOverrides = mutableMapOf<String, Boolean>()
    private val savedOverrides = mutableMapOf<String, String>()
    private val saving = mutableSetOf<String>()
    private val visitCounts = mutableMapOf<String, VisitCountUi>()
    private val countJobs = mutableMapOf<String, Job>()

    init {
        observe()
    }

    fun onOfferActiveChange(restaurantId: String, active: Boolean) {
        val card = card(restaurantId) ?: return
        if (card.isSaving || card.offerActive == active) return
        saving += restaurantId
        activeOverrides[restaurantId] = active
        bannerError = null
        publish()
        viewModelScope.launch {
            when (val result = repository.setOfferActive(restaurantId, active)) {
                is Outcome.Success -> Unit
                is Outcome.Failure -> {
                    activeOverrides.remove(restaurantId)
                    bannerError = result.error.messageRes()
                }
            }
            saving.remove(restaurantId)
            publish()
        }
    }

    fun onOfferTextChange(restaurantId: String, text: String) {
        if (card(restaurantId)?.isSaving == true) return
        drafts[restaurantId] = offerTextDraft(text)
        bannerError = null
        publish()
    }

    fun onSaveOfferText(restaurantId: String) {
        val card = card(restaurantId) ?: return
        if (card.isSaving) return
        when (val normalized = normalizeOfferText(card.draftOfferText)) {
            is Outcome.Failure -> {
                bannerError = normalized.error.messageRes()
                publish()
            }
            is Outcome.Success -> {
                if (normalized.value == card.savedOfferText) return
                drafts[restaurantId] = normalized.value
                saving += restaurantId
                bannerError = null
                publish()
                viewModelScope.launch {
                    when (val result = repository.setOfferText(restaurantId, normalized.value)) {
                        is Outcome.Success -> savedOverrides[restaurantId] = normalized.value
                        is Outcome.Failure -> bannerError = result.error.messageRes()
                    }
                    saving.remove(restaurantId)
                    publish()
                }
            }
        }
    }

    fun onRetryVisitCount(restaurantId: String) {
        if (serverRestaurants.none { it.id == restaurantId }) return
        loadVisitCount(restaurantId, keepCurrent = false)
        publish()
    }

    /** Reloads visit counts when the dashboard is shown again. Keeps the number already on screen until the new count arrives. */
    fun onScreenVisible() {
        if (serverRestaurants.isEmpty()) return
        serverRestaurants.forEach { loadVisitCount(it.id, keepCurrent = true) }
        publish()
    }

    fun onRetry() {
        retries.update { it + 1 }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe() {
        viewModelScope.launch {
            combine(authRepository.currentUid, retries) { uid, _ -> uid }
                .flatMapLatest { uid ->
                    resetForNewQuery()
                    when (uid) {
                        null -> flowOf(MerchantRestaurantsState.Failed(AppError.PERMISSION_DENIED))
                        else -> repository.observeRestaurants(uid)
                    }
                }
                .collect(::applyRemote)
        }
    }

    private fun applyRemote(state: MerchantRestaurantsState) {
        when (state) {
            MerchantRestaurantsState.Loading -> {
                if (phase != Phase.READY) phase = Phase.LOADING
            }
            MerchantRestaurantsState.Empty -> {
                forgetAllRestaurants()
                phase = Phase.EMPTY
            }
            is MerchantRestaurantsState.Failed -> {
                phase = Phase.FAILED
                failureError = state.error.messageRes() ?: R.string.error_unknown
            }
            is MerchantRestaurantsState.Loaded -> {
                phase = Phase.READY
                applyRestaurants(state.restaurants)
            }
        }
        publish()
    }

    private fun applyRestaurants(restaurants: List<Restaurant>) {
        val sorted = restaurants.sortedWith(compareBy({ it.name }, { it.id }))
        forgetRemoved(sorted.map { it.id }.toSet())
        sorted.forEach { restaurant ->
            val previous = savedText[restaurant.id]
            val draft = drafts[restaurant.id]
            if (draft == null || draft == previous) {
                drafts[restaurant.id] = restaurant.offerText
            }
            savedText[restaurant.id] = restaurant.offerText
            if (activeOverrides[restaurant.id] == restaurant.offerActive) {
                activeOverrides.remove(restaurant.id)
            }
            if (savedOverrides[restaurant.id] == restaurant.offerText) {
                savedOverrides.remove(restaurant.id)
            }
        }
        serverRestaurants = sorted
        sorted.forEach { restaurant ->
            if (restaurant.id !in visitCounts) loadVisitCount(restaurant.id, keepCurrent = false)
        }
    }

    private fun loadVisitCount(restaurantId: String, keepCurrent: Boolean) {
        if (!keepCurrent) visitCounts[restaurantId] = VisitCountUi.Loading
        countJobs[restaurantId]?.cancel()
        countJobs[restaurantId] = viewModelScope.launch {
            val outcome = repository.countVisits(restaurantId)
            ensureActive()
            if (serverRestaurants.none { it.id == restaurantId }) return@launch
            visitCounts[restaurantId] = when (outcome) {
                is Outcome.Success -> VisitCountUi.Ready(outcome.value)
                is Outcome.Failure -> VisitCountUi.Failed(
                    outcome.error.messageRes() ?: R.string.error_unknown,
                )
            }
            publish()
        }
    }

    private fun resetForNewQuery() {
        countJobs.values.forEach { it.cancel() }
        countJobs.clear()
        forgetAllRestaurants()
        bannerError = null
        failureError = null
        phase = Phase.LOADING
        publish()
    }

    private fun forgetAllRestaurants() {
        forgetRemoved(emptySet())
        serverRestaurants = emptyList()
    }

    private fun forgetRemoved(ids: Set<String>) {
        val removed = savedText.keys - ids
        removed.forEach { id ->
            drafts.remove(id)
            savedText.remove(id)
            activeOverrides.remove(id)
            savedOverrides.remove(id)
            saving.remove(id)
            visitCounts.remove(id)
            countJobs.remove(id)?.cancel()
        }
    }

    private fun card(restaurantId: String): MerchantRestaurantCard? =
        (_uiState.value as? MerchantDashboardUiState.Ready)
            ?.restaurants
            ?.find { it.id == restaurantId }

    private fun publish() {
        _uiState.value = when (phase) {
            Phase.LOADING -> MerchantDashboardUiState.Loading
            Phase.EMPTY -> MerchantDashboardUiState.NoRestaurant
            Phase.FAILED -> MerchantDashboardUiState.Failed(failureError ?: R.string.error_unknown)
            Phase.READY -> MerchantDashboardUiState.Ready(
                restaurants = serverRestaurants.map { restaurant ->
                    MerchantRestaurantCard(
                        id = restaurant.id,
                        name = restaurant.name,
                        validated = restaurant.validated,
                        offerActive = activeOverrides[restaurant.id] ?: restaurant.offerActive,
                        savedOfferText = savedOverrides[restaurant.id] ?: restaurant.offerText,
                        draftOfferText = drafts[restaurant.id] ?: restaurant.offerText,
                        isSaving = restaurant.id in saving,
                        visitCount = visitCounts[restaurant.id] ?: VisitCountUi.Loading,
                    )
                },
                errorRes = bannerError,
            )
        }
    }

    private enum class Phase { LOADING, EMPTY, FAILED, READY }

    companion object {
        val Factory = appViewModelFactory { container ->
            MerchantDashboardViewModel(
                container.authRepository,
                container.merchantDashboardRepository,
            )
        }
    }
}
