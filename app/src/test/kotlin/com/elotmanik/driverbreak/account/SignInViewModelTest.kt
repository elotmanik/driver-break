package com.elotmanik.driverbreak.account

import android.content.ContextWrapper
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.account.signin.SignInMode
import com.elotmanik.driverbreak.account.signin.SignInViewModel
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeGoogleCredentialProvider
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class SignInViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository()

    private fun viewModel(google: FakeGoogleCredentialProvider = FakeGoogleCredentialProvider()) =
        SignInViewModel(auth, google)

    @Test
    fun missingEmailOrPasswordShowsErrorWithoutCallingFirebase() {
        val vm = viewModel()
        vm.onEmailChange("karim@example.com")
        vm.onSubmit()

        assertEquals(R.string.error_missing_credentials, vm.uiState.value.errorRes)
        assertEquals(emptyList<String>(), auth.calls)
    }

    @Test
    fun signInUsesEmailAndPassword() {
        val vm = viewModel()
        vm.onEmailChange("karim@example.com")
        vm.onPasswordChange("secret1")
        vm.onSubmit()

        assertEquals(listOf("signIn:karim@example.com"), auth.calls)
        assertNull(vm.uiState.value.errorRes)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun createAccountModeCreatesAccount() {
        val vm = viewModel()
        vm.onToggleMode()
        vm.onEmailChange("karim@example.com")
        vm.onPasswordChange("secret1")
        vm.onSubmit()

        assertEquals(SignInMode.CREATE_ACCOUNT, vm.uiState.value.mode)
        assertEquals(listOf("create:karim@example.com"), auth.calls)
    }

    @Test
    fun wrongPasswordShowsActionableMessage() {
        auth.nextResult = Outcome.Failure(AppError.INVALID_CREDENTIALS)
        val vm = viewModel()
        vm.onEmailChange("karim@example.com")
        vm.onPasswordChange("wrong")
        vm.onSubmit()

        assertEquals(R.string.error_invalid_credentials, vm.uiState.value.errorRes)
        assertEquals("wrong", vm.uiState.value.password)
    }

    @Test
    fun googleSignInPassesIdTokenToFirebase() {
        val vm = viewModel()
        vm.onGoogleSignIn(ContextWrapper(null))

        assertEquals(listOf("google:google-id-token"), auth.calls)
    }

    @Test
    fun cancelledGoogleSignInShowsNoError() {
        val vm = viewModel(FakeGoogleCredentialProvider(result = Outcome.Failure(AppError.CANCELLED)))
        vm.onGoogleSignIn(ContextWrapper(null))

        assertNull(vm.uiState.value.errorRes)
        assertEquals(emptyList<String>(), auth.calls)
    }

    @Test
    fun googleButtonHiddenWithoutClientId() {
        assertFalse(viewModel(FakeGoogleCredentialProvider(isAvailable = false)).uiState.value.isGoogleAvailable)
    }
}
