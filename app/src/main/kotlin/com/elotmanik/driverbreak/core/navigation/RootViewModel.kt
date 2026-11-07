package com.elotmanik.driverbreak.core.navigation

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.ProfileState
import com.elotmanik.driverbreak.core.data.UserProfileRepository
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * What the root shows. [sessionKey] identifies the session (the signed-in uid,
 * or [SIGNED_OUT_SESSION]); screens get a fresh ViewModel store when it changes.
 */
data class RootState(
    val sessionKey: String,
    val screen: RootUiState,
)

const val SIGNED_OUT_SESSION = "signed-out"

/** Which part of the app to show, from the sign-in state and the profile's role. */
sealed interface RootUiState {
    data object Loading : RootUiState
    data object SignedOut : RootUiState
    data object ChoosingRole : RootUiState
    data object Driver : RootUiState
    data object Merchant : RootUiState
    data object Admin : RootUiState
    data class Failed(@param:StringRes val errorRes: Int) : RootUiState
}

class RootViewModel(
    private val authRepository: AuthRepository,
    private val userProfileRepository: UserProfileRepository,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<RootState> = authRepository.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(RootState(SIGNED_OUT_SESSION, RootUiState.SignedOut))
            } else {
                userProfileRepository.observeProfile(uid).map { RootState(uid, toRootState(it)) }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            RootState(SIGNED_OUT_SESSION, RootUiState.Loading),
        )

    fun onSignOut() {
        authRepository.signOut()
    }

    private fun toRootState(profile: ProfileState): RootUiState = when (profile) {
        ProfileState.Loading -> RootUiState.Loading
        ProfileState.Missing -> RootUiState.ChoosingRole
        is ProfileState.Failed -> RootUiState.Failed(profile.error.messageRes() ?: R.string.error_unknown)
        is ProfileState.Loaded -> when (profile.profile.role) {
            UserRole.DRIVER -> RootUiState.Driver
            UserRole.MERCHANT -> RootUiState.Merchant
            UserRole.ADMIN -> RootUiState.Admin
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        val Factory = appViewModelFactory {
            RootViewModel(it.authRepository, it.userProfileRepository)
        }
    }
}
