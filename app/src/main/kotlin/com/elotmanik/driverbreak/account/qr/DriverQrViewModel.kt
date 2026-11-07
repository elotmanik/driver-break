package com.elotmanik.driverbreak.account.qr

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.ProfileState
import com.elotmanik.driverbreak.core.data.UserProfileRepository
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DriverQrUiState {
    data object Loading : DriverQrUiState

    data class Ready(
        val qrToken: String,
        val isRegenerating: Boolean = false,
        @param:StringRes val errorRes: Int? = null,
    ) : DriverQrUiState

    data class Failed(@param:StringRes val errorRes: Int) : DriverQrUiState
}

/**
 * Shows the driver's QR code. The token lives on the driver's profile and is
 * written only by the issueQrToken Cloud Function. A driver with none gets one
 * automatic request, and only once the server has confirmed the profile. A
 * cached snapshot can arrive before that write is visible, and asking then is
 * refused. A later empty snapshot does not request another token, because that
 * would replace a code the driver may already be showing. After a failed
 * automatic request, only retry or regenerate asks again.
 */
class DriverQrViewModel(
    private val authRepository: AuthRepository,
    private val userProfileRepository: UserProfileRepository,
    private val qrTokenRepository: QrTokenRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DriverQrUiState>(DriverQrUiState.Loading)
    val uiState: StateFlow<DriverQrUiState> = _uiState.asStateFlow()

    private var isIssuing = false

    /** Automatic issue runs at most once. Retry and regenerate do not use this flag. */
    private var hasAttemptedAutomaticIssue = false

    init {
        observeProfile()
    }

    fun onRegenerate() {
        val state = _uiState.value as? DriverQrUiState.Ready ?: return
        if (state.isRegenerating) return
        _uiState.value = state.copy(isRegenerating = true, errorRes = null)
        issueToken()
    }

    fun onRetry() {
        _uiState.value = DriverQrUiState.Loading
        issueToken()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeProfile() {
        viewModelScope.launch {
            authRepository.currentUid.flatMapLatest { uid ->
                if (uid == null) flowOf(null) else userProfileRepository.observeProfile(uid)
            }.collect { profile ->
                when (profile) {
                    null -> _uiState.value = DriverQrUiState.Failed(R.string.error_permission_denied)
                    ProfileState.Loading -> Unit
                    ProfileState.Missing -> _uiState.value = DriverQrUiState.Failed(R.string.error_invalid_profile)
                    is ProfileState.Failed -> _uiState.value =
                        DriverQrUiState.Failed(profile.error.messageRes() ?: R.string.error_unknown)
                    is ProfileState.Loaded -> {
                        val token = profile.profile.qrToken
                        if (token.isNullOrEmpty()) {
                            // Cache can show the new profile before the server has it.
                            // issueQrToken would be refused, so that snapshot does not
                            // count as the one automatic request.
                            val serverConfirmed = !profile.fromCache
                            val alreadyShowingCode = _uiState.value is DriverQrUiState.Ready
                            if (serverConfirmed && !hasAttemptedAutomaticIssue && !alreadyShowingCode) {
                                hasAttemptedAutomaticIssue = true
                                issueToken()
                            }
                        } else {
                            _uiState.update { current ->
                                // Keep a pending regeneration spinner until the call returns.
                                val regenerating = (current as? DriverQrUiState.Ready)?.isRegenerating == true && isIssuing
                                DriverQrUiState.Ready(qrToken = token, isRegenerating = regenerating)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun issueToken() {
        if (isIssuing) return
        isIssuing = true
        viewModelScope.launch {
            val result = qrTokenRepository.issueQrToken()
            isIssuing = false
            _uiState.update { current ->
                when (result) {
                    is Outcome.Success -> DriverQrUiState.Ready(qrToken = result.value)
                    is Outcome.Failure -> {
                        val errorRes = result.error.messageRes() ?: R.string.error_unknown
                        if (current is DriverQrUiState.Ready) {
                            current.copy(isRegenerating = false, errorRes = errorRes)
                        } else {
                            DriverQrUiState.Failed(errorRes)
                        }
                    }
                }
            }
        }
    }

    companion object {
        val Factory = appViewModelFactory {
            DriverQrViewModel(it.authRepository, it.userProfileRepository, it.qrTokenRepository)
        }
    }
}
