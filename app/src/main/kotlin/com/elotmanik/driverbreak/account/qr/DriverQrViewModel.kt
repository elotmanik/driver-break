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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
 * automatic request, and only once the server has committed the profile. A
 * cached snapshot or a local write that is still pending does not count. If
 * that confirmation never arrives, the screen shows a network error so the
 * driver can retry. A later empty snapshot does not request another token.
 * After a failed automatic request, only retry or regenerate asks again.
 */
class DriverQrViewModel(
    private val authRepository: AuthRepository,
    private val userProfileRepository: UserProfileRepository,
    private val qrTokenRepository: QrTokenRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DriverQrUiState>(DriverQrUiState.Loading)
    val uiState: StateFlow<DriverQrUiState> = _uiState.asStateFlow()

    private var isIssuing = false

    /** Automatic issue runs at most once for the signed-in driver. Retry and regenerate do not use this flag. */
    private var hasAttemptedAutomaticIssue = false

    /** Drops the result of an issue started for a previous signed-in driver. */
    private var sessionGeneration = 0

    private var confirmationWait: Job? = null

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
        cancelConfirmationWait()
        _uiState.value = DriverQrUiState.Loading
        issueToken()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeProfile() {
        viewModelScope.launch {
            authRepository.currentUid.flatMapLatest { uid ->
                // A new driver must not keep the previous code or the previous attempt.
                sessionGeneration++
                hasAttemptedAutomaticIssue = false
                isIssuing = false
                cancelConfirmationWait()
                _uiState.value = DriverQrUiState.Loading
                if (uid == null) flowOf(null) else userProfileRepository.observeProfile(uid)
            }.collect { profile ->
                when (profile) {
                    null -> {
                        cancelConfirmationWait()
                        _uiState.value = DriverQrUiState.Failed(R.string.error_permission_denied)
                    }
                    ProfileState.Loading -> _uiState.value = DriverQrUiState.Loading
                    ProfileState.Missing -> {
                        cancelConfirmationWait()
                        _uiState.value = DriverQrUiState.Failed(R.string.error_invalid_profile)
                    }
                    is ProfileState.Failed -> {
                        cancelConfirmationWait()
                        _uiState.value = DriverQrUiState.Failed(profile.error.messageRes() ?: R.string.error_unknown)
                    }
                    is ProfileState.Loaded -> {
                        val token = profile.profile.qrToken
                        if (token.isNullOrEmpty()) {
                            onEmptyToken(profile)
                        } else {
                            cancelConfirmationWait()
                            _uiState.update { current ->
                                val ready = current as? DriverQrUiState.Ready
                                // Keep a pending regeneration spinner until the call returns.
                                val regenerating = ready?.isRegenerating == true && isIssuing
                                // Keep a regenerate error while the same code is still shown.
                                val errorRes = ready?.errorRes?.takeIf { ready.qrToken == token }
                                DriverQrUiState.Ready(qrToken = token, isRegenerating = regenerating, errorRes = errorRes)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun onEmptyToken(profile: ProfileState.Loaded) {
        val alreadyShowingCode = _uiState.value is DriverQrUiState.Ready
        if (alreadyShowingCode) {
            cancelConfirmationWait()
            return
        }
        if (!profile.confirmedByServer) {
            // Offline, or the write is still queued: asking now is refused.
            awaitServerConfirmation()
            return
        }
        cancelConfirmationWait()
        // A failed automatic attempt is not repeated for a later empty snapshot.
        if (!hasAttemptedAutomaticIssue && issueToken()) {
            hasAttemptedAutomaticIssue = true
        }
    }

    /** Shows a retryable error when the server never confirms the profile. */
    private fun awaitServerConfirmation() {
        if (confirmationWait?.isActive == true) return
        confirmationWait = viewModelScope.launch {
            delay(SERVER_CONFIRMATION_TIMEOUT_MILLIS)
            if (!hasAttemptedAutomaticIssue && _uiState.value !is DriverQrUiState.Ready) {
                _uiState.value = DriverQrUiState.Failed(R.string.error_network)
            }
        }
    }

    private fun cancelConfirmationWait() {
        confirmationWait?.cancel()
        confirmationWait = null
    }

    /** Returns false when a request is already in flight, without counting a new attempt. */
    private fun issueToken(): Boolean {
        if (isIssuing) return false
        isIssuing = true
        cancelConfirmationWait()
        val generation = sessionGeneration
        viewModelScope.launch {
            val result = qrTokenRepository.issueQrToken()
            if (generation != sessionGeneration) return@launch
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
        return true
    }

    companion object {
        /** Same wait as creating the profile: the write is queued while offline. */
        internal const val SERVER_CONFIRMATION_TIMEOUT_MILLIS = 15_000L

        val Factory = appViewModelFactory {
            DriverQrViewModel(it.authRepository, it.userProfileRepository, it.qrTokenRepository)
        }
    }
}
