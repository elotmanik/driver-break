package com.elotmanik.driverbreak.core.navigation

import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeUserProfileRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RootViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository()
    private val profiles = FakeUserProfileRepository()
    private val user = AuthUser("u1", "u1@example.com", null)

    private fun TestScope.viewModel(): RootViewModel {
        val vm = RootViewModel(auth, profiles)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    private fun profile(role: UserRole) = UserProfile("u1", role, "Name", "u1@example.com", null, null)

    @Test
    fun signedOutUserSeesSignIn() = runTest {
        assertEquals(RootUiState.SignedOut, viewModel().uiState.value.screen)
    }

    @Test
    fun signedInUserWithoutProfileChoosesRole() = runTest {
        auth.signIn(user)
        assertEquals(RootUiState.ChoosingRole, viewModel().uiState.value.screen)
    }

    @Test
    fun roleDecidesHomeScreen() = runTest {
        auth.signIn(user)
        val vm = viewModel()

        profiles.setProfile(profile(UserRole.DRIVER))
        assertEquals(RootUiState.Driver, vm.uiState.value.screen)

        profiles.setProfile(profile(UserRole.MERCHANT))
        assertEquals(RootUiState.Merchant, vm.uiState.value.screen)

        profiles.setProfile(profile(UserRole.ADMIN))
        assertEquals(RootUiState.Admin, vm.uiState.value.screen)
    }

    @Test
    fun sessionKeyFollowsTheSignedInUser() = runTest {
        val vm = viewModel()
        assertEquals(SIGNED_OUT_SESSION, vm.uiState.value.sessionKey)

        auth.signIn(user)
        assertEquals("u1", vm.uiState.value.sessionKey)

        vm.onSignOut()
        auth.signIn(AuthUser("u2", "u2@example.com", null))
        assertEquals("u2", vm.uiState.value.sessionKey)
    }

    @Test
    fun signingOutReturnsToSignIn() = runTest {
        auth.signIn(user)
        profiles.setProfile(profile(UserRole.DRIVER))
        val vm = viewModel()

        vm.onSignOut()
        assertEquals(RootUiState.SignedOut, vm.uiState.value.screen)
    }
}
