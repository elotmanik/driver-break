package com.elotmanik.driverbreak.account

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.account.qr.DriverQrUiState
import com.elotmanik.driverbreak.account.qr.DriverQrViewModel
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.ProfileState
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeQrTokenRepository
import com.elotmanik.driverbreak.testing.FakeUserProfileRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DriverQrViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser("d1", "driver@example.com", "Driver"))
    private val profiles = FakeUserProfileRepository()
    private val tokens = FakeQrTokenRepository(profiles)

    private fun driver(qrToken: String?) =
        UserProfile("d1", UserRole.DRIVER, "Driver", "driver@example.com", qrToken, createdAt = null)

    private fun viewModel() = DriverQrViewModel(auth, profiles, tokens)

    @Test
    fun existingTokenIsShownWithoutIssuingANewOne() {
        profiles.setProfile(driver("existing"))
        val vm = viewModel()

        assertEquals(DriverQrUiState.Ready("existing"), vm.uiState.value)
        assertEquals(0, tokens.calls)
    }

    @Test
    fun driverWithoutTokenGetsOneIssued() {
        profiles.setProfile(driver(null))
        val vm = viewModel()

        assertEquals(1, tokens.calls)
        assertEquals("token-1", (vm.uiState.value as DriverQrUiState.Ready).qrToken)
    }

    @Test
    fun regenerateShowsTheNewToken() {
        profiles.setProfile(driver("existing"))
        val vm = viewModel()
        vm.onRegenerate()

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun failedRegenerationKeepsCurrentCodeAndShowsError() {
        profiles.setProfile(driver("existing"))
        tokens.failWith = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        vm.onRegenerate()

        assertEquals(DriverQrUiState.Ready("existing", errorRes = R.string.error_network), vm.uiState.value)
    }

    @Test
    fun followsTheSignedInDriver() {
        profiles.setProfile(driver("token-a"))
        profiles.setProfile(
            UserProfile("d2", UserRole.DRIVER, "Other", "other@example.com", "token-b", createdAt = null),
        )
        val vm = viewModel()
        assertEquals(DriverQrUiState.Ready("token-a"), vm.uiState.value)

        auth.signIn(AuthUser("d2", "other@example.com", "Other"))
        assertEquals(DriverQrUiState.Ready("token-b"), vm.uiState.value)
    }

    @Test
    fun signedOutDriverSeesNoCode() {
        profiles.setProfile(driver("token-a"))
        val vm = viewModel()
        auth.signOut()

        assertEquals(DriverQrUiState.Failed(R.string.error_permission_denied), vm.uiState.value)
    }

    @Test
    fun cachedEmptyTokenWaitsForTheServerBeforeIssuing() {
        profiles.profiles.value = mapOf("d1" to ProfileState.Loaded(driver(null), fromCache = true))
        val vm = viewModel()

        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Loading, vm.uiState.value)

        profiles.setProfile(driver(null))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun emptyTokenSnapshotAfterSuccessfulIssueDoesNotIssueAgain() {
        profiles.setProfile(driver(null))
        val vm = viewModel()
        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)

        profiles.setProfile(driver(null))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun emptyTokenSnapshotAfterFailedIssueDoesNotIssueAgain() {
        profiles.setProfile(driver(null))
        tokens.failWith = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Failed(R.string.error_network), vm.uiState.value)

        tokens.failWith = null
        profiles.setProfile(driver(null).copy(name = "Still hungry"))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Failed(R.string.error_network), vm.uiState.value)

        vm.onRetry()
        assertEquals(2, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-2"), vm.uiState.value)
    }

    @Test
    fun emptyTokenSnapshotDoesNotReplaceACodeAlreadyShown() {
        profiles.setProfile(driver("existing"))
        val vm = viewModel()

        profiles.setProfile(driver(""))

        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Ready("existing"), vm.uiState.value)
    }

    @Test
    fun failedFirstIssueShowsRetryableError() {
        profiles.setProfile(driver(null))
        tokens.failWith = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()

        assertEquals(DriverQrUiState.Failed(R.string.error_network), vm.uiState.value)

        tokens.failWith = null
        vm.onRetry()
        assertEquals("token-2", (vm.uiState.value as DriverQrUiState.Ready).qrToken)
    }
}
