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
import com.elotmanik.driverbreak.account.qr.DriverQrViewModel.Companion.SERVER_CONFIRMATION_TIMEOUT_MILLIS
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeQrTokenRepository
import com.elotmanik.driverbreak.testing.FakeUserProfileRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DriverQrViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val auth = FakeAuthRepository(AuthUser("d1", "driver@example.com", "Driver"))
    private val profiles = FakeUserProfileRepository()
    private val tokens = FakeQrTokenRepository(profiles)

    private fun driver(qrToken: String?) =
        UserProfile("d1", UserRole.DRIVER, "Driver", "driver@example.com", qrToken, createdAt = null)

    private fun viewModel() = DriverQrViewModel(auth, profiles, tokens)

    private fun emit(profile: UserProfile, fromCache: Boolean, hasPendingWrites: Boolean) {
        profiles.profiles.value = mapOf(
            profile.uid to ProfileState.Loaded(profile, fromCache, hasPendingWrites),
        )
    }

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
    fun regenerationRefusedAsTooSoonKeepsCurrentCodeAndAsksToWait() {
        profiles.setProfile(driver("existing"))
        tokens.failWith = Outcome.Failure(AppError.TOO_SOON)
        val vm = viewModel()
        vm.onRegenerate()

        assertEquals(DriverQrUiState.Ready("existing", errorRes = R.string.error_too_soon), vm.uiState.value)
    }

    @Test
    fun regenerateErrorSurvivesASnapshotWithTheSameToken() {
        profiles.setProfile(driver("existing"))
        tokens.failWith = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        vm.onRegenerate()
        assertEquals(DriverQrUiState.Ready("existing", errorRes = R.string.error_network), vm.uiState.value)

        profiles.setProfile(driver("existing").copy(name = "Renamed"))

        assertEquals(DriverQrUiState.Ready("existing", errorRes = R.string.error_network), vm.uiState.value)
    }

    @Test
    fun regenerateErrorClearsWhenTheTokenChanges() {
        profiles.setProfile(driver("existing"))
        tokens.failWith = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        vm.onRegenerate()

        profiles.setProfile(driver("rotated"))

        assertEquals(DriverQrUiState.Ready("rotated"), vm.uiState.value)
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
        emit(driver(null), fromCache = true, hasPendingWrites = false)
        val vm = viewModel()

        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Loading, vm.uiState.value)

        profiles.setProfile(driver(null))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun pendingWriteDoesNotIssueUntilTheServerCommits() {
        emit(driver(null), fromCache = false, hasPendingWrites = true)
        val vm = viewModel()

        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Loading, vm.uiState.value)

        profiles.setProfile(driver(null))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun cacheOnlyEmptyTokenShowsARetryableError() {
        emit(driver(null), fromCache = true, hasPendingWrites = false)
        val vm = viewModel()

        dispatcher.scheduler.advanceTimeBy(SERVER_CONFIRMATION_TIMEOUT_MILLIS - 1)
        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Loading, vm.uiState.value)

        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(0, tokens.calls)
        assertEquals(DriverQrUiState.Failed(R.string.error_network), vm.uiState.value)

        vm.onRetry()
        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun serverConfirmationAfterTheWaitStillIssuesOnce() {
        emit(driver(null), fromCache = true, hasPendingWrites = false)
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(DriverQrUiState.Failed(R.string.error_network), vm.uiState.value)

        profiles.setProfile(driver(null))

        assertEquals(1, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)
    }

    @Test
    fun newDriverGetsAnAutomaticTokenAfterThePreviousDriver() {
        profiles.setProfile(driver(null))
        val vm = viewModel()
        assertEquals(DriverQrUiState.Ready("token-1"), vm.uiState.value)

        auth.signIn(AuthUser("d2", "other@example.com", "Other"))
        assertEquals(DriverQrUiState.Failed(R.string.error_invalid_profile), vm.uiState.value)

        profiles.setProfile(
            UserProfile("d2", UserRole.DRIVER, "Other", "other@example.com", qrToken = null, createdAt = null),
        )

        assertEquals(2, tokens.calls)
        assertEquals(DriverQrUiState.Ready("token-2"), vm.uiState.value)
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
