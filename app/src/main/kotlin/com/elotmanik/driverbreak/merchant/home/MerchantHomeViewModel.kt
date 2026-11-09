package com.elotmanik.driverbreak.merchant.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.merchant.restaurant.MerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.restaurant.OwnRestaurantState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the merchant home shows, from the merchant's own restaurant. */
sealed interface MerchantHomeUiState {
    data object Loading : MerchantHomeUiState

    /** No restaurant yet: the merchant signs it up. */
    data object SignUp : MerchantHomeUiState

    /** Signed up, waiting for the admin. Drivers do not see it yet. */
    data class Pending(val name: String, val address: String) : MerchantHomeUiState

    /** Validated by the admin. Drivers see it while its offer is active. */
    data class Validated(val name: String, val address: String, val offerActive: Boolean) : MerchantHomeUiState

    data class Failed(@param:StringRes val errorRes: Int) : MerchantHomeUiState
}

class MerchantHomeViewModel(
    authRepository: AuthRepository,
    private val restaurantRepository: MerchantRestaurantRepository,
) : ViewModel() {

    /** Bumped by [onRetry] to listen again after a failure. */
    private val attempt = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MerchantHomeUiState> = combine(authRepository.currentUid, attempt) { uid, _ -> uid }
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(MerchantHomeUiState.Loading)
            } else {
                restaurantRepository.observeOwnRestaurant(uid).map(::toUiState)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MerchantHomeUiState.Loading)

    fun onRetry() {
        attempt.value += 1
    }

    private fun toUiState(state: OwnRestaurantState): MerchantHomeUiState = when (state) {
        OwnRestaurantState.Loading -> MerchantHomeUiState.Loading
        OwnRestaurantState.None -> MerchantHomeUiState.SignUp
        is OwnRestaurantState.Failed -> MerchantHomeUiState.Failed(state.error.messageRes() ?: R.string.error_unknown)
        is OwnRestaurantState.Loaded -> with(state.restaurant) {
            if (validated) {
                MerchantHomeUiState.Validated(name, address, offerActive)
            } else {
                MerchantHomeUiState.Pending(name, address)
            }
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        val Factory = appViewModelFactory {
            MerchantHomeViewModel(it.authRepository, it.merchantRestaurantRepository)
        }
    }
}
