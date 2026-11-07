package com.elotmanik.driverbreak.account.signin

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SignInMode { SIGN_IN, CREATE_ACCOUNT }

data class SignInUiState(
    val email: String = "",
    val password: String = "",
    val mode: SignInMode = SignInMode.SIGN_IN,
    val isLoading: Boolean = false,
    val isGoogleAvailable: Boolean = false,
    @param:StringRes val errorRes: Int? = null,
)

/**
 * Signs in with email and password or Google. Once signed in, the app root
 * moves on to role selection or the user's home screen.
 */
class SignInViewModel(
    private val authRepository: AuthRepository,
    private val googleCredentialProvider: GoogleCredentialProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SignInUiState(isGoogleAvailable = googleCredentialProvider.isAvailable),
    )
    val uiState: StateFlow<SignInUiState> = _uiState.asStateFlow()

    fun onEmailChange(email: String) = _uiState.update { it.copy(email = email, errorRes = null) }

    fun onPasswordChange(password: String) = _uiState.update { it.copy(password = password, errorRes = null) }

    fun onToggleMode() = _uiState.update {
        val mode = if (it.mode == SignInMode.SIGN_IN) SignInMode.CREATE_ACCOUNT else SignInMode.SIGN_IN
        it.copy(mode = mode, errorRes = null)
    }

    fun onSubmit() {
        val state = _uiState.value
        if (state.isLoading) return
        if (state.email.isBlank() || state.password.isEmpty()) {
            _uiState.update { it.copy(errorRes = R.string.error_missing_credentials) }
            return
        }
        runSignIn {
            when (state.mode) {
                SignInMode.SIGN_IN -> authRepository.signInWithEmail(state.email, state.password)
                SignInMode.CREATE_ACCOUNT -> authRepository.createAccountWithEmail(state.email, state.password)
            }
        }
    }

    /** [activityContext] is only used to show the account picker; it is not kept. */
    fun onGoogleSignIn(activityContext: Context) {
        if (_uiState.value.isLoading) return
        runSignIn {
            when (val token = googleCredentialProvider.getIdToken(activityContext)) {
                is Outcome.Failure -> token
                is Outcome.Success -> authRepository.signInWithGoogle(token.value)
            }
        }
    }

    private fun runSignIn(block: suspend () -> Outcome<Unit>) {
        _uiState.update { it.copy(isLoading = true, errorRes = null) }
        viewModelScope.launch {
            val result = block()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    password = if (result is Outcome.Success) "" else it.password,
                    errorRes = (result as? Outcome.Failure)?.error?.messageRes(),
                )
            }
        }
    }

    companion object {
        val Factory = appViewModelFactory {
            SignInViewModel(it.authRepository, it.googleCredentialProvider)
        }
    }
}
