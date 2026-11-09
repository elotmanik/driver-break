package com.elotmanik.driverbreak.merchant.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardRepository
import com.elotmanik.driverbreak.merchant.dashboard.MerchantRestaurantsState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Which merchant screen to show, from whether the merchant has a restaurant. */
sealed interface MerchantHomeUiState {
    data object Loading : MerchantHomeUiState

    /** The server confirms there is no restaurant yet: the merchant signs it up. */
    data object SignUp : MerchantHomeUiState

    /** At least one restaurant, validated or still waiting for the admin. */
    data object Dashboard : MerchantHomeUiState

    data class Failed(@param:StringRes val errorRes: Int) : MerchantHomeUiState
}

class MerchantHomeViewModel(
    authRepository: AuthRepository,
    private val restaurantsRepository: MerchantDashboardRepository,
) : ViewModel() {

    /** Bumped by [onRetry] to listen again after a failure. */
    private val attempt = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MerchantHomeUiState> = combine(authRepository.currentUid, attempt) { uid, _ -> uid }
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(MerchantHomeUiState.Loading)
            } else {
                restaurantsRepository.observeRestaurants(uid).map(::toUiState)
            }
        }
        // The dashboard keeps its own state: a restaurant edit must not rebuild it.
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MerchantHomeUiState.Loading)

    fun onRetry() {
        attempt.value += 1
    }

    private fun toUiState(state: MerchantRestaurantsState): MerchantHomeUiState = when (state) {
        MerchantRestaurantsState.Loading -> MerchantHomeUiState.Loading
        MerchantRestaurantsState.Empty -> MerchantHomeUiState.SignUp
        is MerchantRestaurantsState.Loaded -> MerchantHomeUiState.Dashboard
        is MerchantRestaurantsState.Failed ->
            MerchantHomeUiState.Failed(state.error.messageRes() ?: R.string.error_unknown)
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        val Factory = appViewModelFactory {
            MerchantHomeViewModel(it.authRepository, it.merchantDashboardRepository)
        }
    }
}
