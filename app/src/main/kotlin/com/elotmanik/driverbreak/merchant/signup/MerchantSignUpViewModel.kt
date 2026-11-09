package com.elotmanik.driverbreak.merchant.signup

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.merchant.restaurant.MerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MerchantSignUpUiState(
    val name: String = "",
    val address: String = "",
    val parkingInfo: String = "",
    val offerText: String = "",
    val offerActive: Boolean = true,
    val isSaving: Boolean = false,
    @param:StringRes val errorRes: Int? = null,
)

/**
 * The merchant creates their restaurant profile. The address is turned into
 * a position for the driver search. The restaurant starts unvalidated, and
 * the merchant home then shows it as waiting for the admin.
 */
class MerchantSignUpViewModel(
    private val authRepository: AuthRepository,
    private val restaurantRepository: MerchantRestaurantRepository,
    private val geocoder: AddressGeocoder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MerchantSignUpUiState())
    val uiState: StateFlow<MerchantSignUpUiState> = _uiState.asStateFlow()

    /** Kept for the whole form, so a retry after a timeout writes the same restaurant. */
    private val restaurantId: String by lazy { restaurantRepository.newRestaurantId() }

    fun onNameChange(value: String) = edit { it.copy(name = value.take(MAX_NAME_LENGTH)) }

    fun onAddressChange(value: String) = edit { it.copy(address = value.take(MAX_ADDRESS_LENGTH)) }

    fun onParkingInfoChange(value: String) = edit { it.copy(parkingInfo = value.take(MAX_LINE_LENGTH)) }

    fun onOfferTextChange(value: String) = edit { it.copy(offerText = value.take(MAX_LINE_LENGTH)) }

    fun onOfferActiveChange(value: Boolean) = edit { it.copy(offerActive = value) }

    fun onSubmit() {
        val state = _uiState.value
        if (state.isSaving) return
        val name = state.name.trim()
        val address = state.address.trim()
        val ownerUid = authRepository.currentUser()?.uid
        when {
            name.isEmpty() -> showError(R.string.error_missing_restaurant_name)
            address.isEmpty() -> showError(R.string.error_missing_restaurant_address)
            ownerUid == null -> showError(R.string.error_invalid_profile)
            else -> save(ownerUid, name, address, state)
        }
    }

    private fun save(ownerUid: String, name: String, address: String, state: MerchantSignUpUiState) {
        _uiState.update { it.copy(isSaving = true, errorRes = null) }
        viewModelScope.launch {
            val errorRes = when (val position = geocoder.locate(address)) {
                GeocodeResult.NotFound -> R.string.error_address_not_found
                GeocodeResult.Unavailable -> R.string.error_address_unavailable
                is GeocodeResult.Found -> {
                    val draft = RestaurantDraft(
                        name = name,
                        address = address,
                        latitude = position.latitude,
                        longitude = position.longitude,
                        parkingInfo = state.parkingInfo.trim(),
                        offerText = state.offerText.trim(),
                        offerActive = state.offerActive,
                    )
                    val result = restaurantRepository.createRestaurant(restaurantId, ownerUid, draft)
                    (result as? Outcome.Failure)?.error?.messageRes()
                }
            }
            _uiState.update { it.copy(isSaving = false, errorRes = errorRes) }
        }
    }

    private fun edit(change: (MerchantSignUpUiState) -> MerchantSignUpUiState) {
        _uiState.update { if (it.isSaving) it else change(it).copy(errorRes = null) }
    }

    private fun showError(@StringRes errorRes: Int) = _uiState.update { it.copy(errorRes = errorRes) }

    companion object {
        /** These match the size limits in firestore.rules. */
        const val MAX_NAME_LENGTH = 100
        const val MAX_ADDRESS_LENGTH = 300
        const val MAX_LINE_LENGTH = 200

        val Factory = appViewModelFactory {
            MerchantSignUpViewModel(it.authRepository, it.merchantRestaurantRepository, it.addressGeocoder)
        }
    }
}
