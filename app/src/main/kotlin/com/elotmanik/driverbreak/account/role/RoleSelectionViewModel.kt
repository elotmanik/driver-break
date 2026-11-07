package com.elotmanik.driverbreak.account.role

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.UserProfileRepository
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RoleSelectionUiState(
    val name: String = "",
    val selectedRole: UserRole? = null,
    /** Only driver and merchant: the admin role is never offered in the app. */
    val roles: List<UserRole> = UserRole.selectable,
    val isSaving: Boolean = false,
    @param:StringRes val errorRes: Int? = null,
)

/**
 * On first launch, the user picks driver or merchant. Creating the profile
 * moves the app root on to the matching home screen.
 */
class RoleSelectionViewModel(
    private val authRepository: AuthRepository,
    private val userProfileRepository: UserProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoleSelectionUiState(name = defaultName()))
    val uiState: StateFlow<RoleSelectionUiState> = _uiState.asStateFlow()

    fun onNameChange(name: String) = _uiState.update { it.copy(name = name.take(MAX_NAME_LENGTH), errorRes = null) }

    fun onRoleSelected(role: UserRole) {
        if (role in UserRole.selectable) {
            _uiState.update { it.copy(selectedRole = role, errorRes = null) }
        }
    }

    fun onSubmit() {
        val state = _uiState.value
        if (state.isSaving) return
        val name = state.name.trim()
        val role = state.selectedRole
        val user = authRepository.currentUser()
        val email = user?.email
        when {
            name.isEmpty() -> _uiState.update { it.copy(errorRes = R.string.error_missing_name) }
            role == null -> _uiState.update { it.copy(errorRes = R.string.error_missing_role) }
            user == null || email.isNullOrEmpty() ->
                _uiState.update { it.copy(errorRes = R.string.error_invalid_profile) }
            else -> save(user.uid, role, name, email)
        }
    }

    private fun save(uid: String, role: UserRole, name: String, email: String) {
        _uiState.update { it.copy(isSaving = true, errorRes = null) }
        viewModelScope.launch {
            val result = userProfileRepository.createProfile(uid, role, name, email)
            _uiState.update {
                it.copy(isSaving = false, errorRes = (result as? Outcome.Failure)?.error?.messageRes())
            }
        }
    }

    private fun defaultName(): String {
        val user = authRepository.currentUser() ?: return ""
        return user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore('@').orEmpty()
    }

    companion object {
        /** Matches the size limit in firestore.rules. */
        const val MAX_NAME_LENGTH = 100

        val Factory = appViewModelFactory {
            RoleSelectionViewModel(it.authRepository, it.userProfileRepository)
        }
    }
}
