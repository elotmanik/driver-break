package com.elotmanik.driverbreak.account

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.account.role.RoleSelectionViewModel
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeUserProfileRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class RoleSelectionViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser("u1", "karim@example.com", displayName = null))
    private val profiles = FakeUserProfileRepository()

    private fun viewModel() = RoleSelectionViewModel(auth, profiles)

    @Test
    fun onlyDriverAndMerchantAreOffered() {
        assertEquals(listOf(UserRole.DRIVER, UserRole.MERCHANT), viewModel().uiState.value.roles)
    }

    @Test
    fun adminCannotBeSelected() {
        val vm = viewModel()
        vm.onRoleSelected(UserRole.ADMIN)

        assertNull(vm.uiState.value.selectedRole)
    }

    @Test
    fun nameDefaultsToEmailPrefix() {
        assertEquals("karim", viewModel().uiState.value.name)
    }

    @Test
    fun submittingWithoutRoleShowsError() {
        val vm = viewModel()
        vm.onSubmit()

        assertEquals(R.string.error_missing_role, vm.uiState.value.errorRes)
        assertEquals(emptyList<Any>(), profiles.created)
    }

    @Test
    fun submittingWithoutNameShowsError() {
        val vm = viewModel()
        vm.onNameChange("  ")
        vm.onRoleSelected(UserRole.DRIVER)
        vm.onSubmit()

        assertEquals(R.string.error_missing_name, vm.uiState.value.errorRes)
    }

    @Test
    fun choosingDriverCreatesDriverProfile() {
        val vm = viewModel()
        vm.onNameChange("Karim B")
        vm.onRoleSelected(UserRole.DRIVER)
        vm.onSubmit()

        val created = profiles.created.single()
        assertEquals(UserRole.DRIVER, created.role)
        assertEquals("Karim B", created.name)
        assertEquals("karim@example.com", created.email)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun choosingMerchantCreatesMerchantProfile() {
        val vm = viewModel()
        vm.onRoleSelected(UserRole.MERCHANT)
        vm.onSubmit()

        assertEquals(UserRole.MERCHANT, profiles.created.single().role)
    }

    @Test
    fun saveFailureShowsMessage() {
        profiles.createResult = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        vm.onRoleSelected(UserRole.DRIVER)
        vm.onSubmit()

        assertEquals(R.string.error_network, vm.uiState.value.errorRes)
    }
}
