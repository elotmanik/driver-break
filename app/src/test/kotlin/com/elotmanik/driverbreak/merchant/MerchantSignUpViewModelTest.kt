package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.signup.GeocodeResult
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpViewModel
import com.elotmanik.driverbreak.testing.FakeAddressGeocoder
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeMerchantRestaurantRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MerchantSignUpViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser("merchant-1", "marco@example.com", displayName = null))
    private val restaurants = FakeMerchantRestaurantRepository()
    private val geocoder = FakeAddressGeocoder(GeocodeResult.Found(LATITUDE, LONGITUDE))

    private fun viewModel() = MerchantSignUpViewModel(auth, restaurants, geocoder)

    private fun MerchantSignUpViewModel.fillIn() {
        onNameChange("  Chez Marco ")
        onAddressChange(" 12 rue de la République, Lyon ")
        onParkingInfoChange("stationnement souvent disponible")
        onOfferTextChange("sandwich et boisson pour 7 euros")
    }

    @Test
    fun submittingCreatesTheRestaurantAtTheGeocodedPosition() {
        val vm = viewModel()
        vm.fillIn()
        vm.onOfferActiveChange(false)
        vm.onSubmit()

        assertEquals(listOf("12 rue de la République, Lyon"), geocoder.requests)
        val created = restaurants.created.single()
        assertEquals("merchant-1", created.ownerUid)
        assertEquals(
            RestaurantDraft(
                name = "Chez Marco",
                address = "12 rue de la République, Lyon",
                latitude = LATITUDE,
                longitude = LONGITUDE,
                parkingInfo = "stationnement souvent disponible",
                offerText = "sandwich et boisson pour 7 euros",
                offerActive = false,
            ),
            created.draft,
        )
        assertFalse(vm.uiState.value.isSaving)
        assertNull(vm.uiState.value.errorRes)
    }

    @Test
    fun offerIsActiveByDefaultAndOptional() {
        val vm = viewModel()
        vm.onNameChange("Chez Marco")
        vm.onAddressChange("12 rue de la République, Lyon")
        vm.onSubmit()

        val draft = restaurants.created.single().draft
        assertTrue(draft.offerActive)
        assertEquals("", draft.offerText)
        assertEquals("", draft.parkingInfo)
    }

    @Test
    fun submittingWithoutNameShowsErrorAndCreatesNothing() {
        val vm = viewModel()
        vm.onAddressChange("12 rue de la République, Lyon")
        vm.onSubmit()

        assertEquals(R.string.error_missing_restaurant_name, vm.uiState.value.errorRes)
        assertTrue(restaurants.created.isEmpty())
        assertTrue(geocoder.requests.isEmpty())
    }

    @Test
    fun submittingWithoutAddressShowsErrorAndCreatesNothing() {
        val vm = viewModel()
        vm.onNameChange("Chez Marco")
        vm.onAddressChange("   ")
        vm.onSubmit()

        assertEquals(R.string.error_missing_restaurant_address, vm.uiState.value.errorRes)
        assertTrue(restaurants.created.isEmpty())
    }

    @Test
    fun unknownAddressShowsErrorAndCreatesNothing() {
        geocoder.result = GeocodeResult.NotFound
        val vm = viewModel()
        vm.fillIn()
        vm.onSubmit()

        assertEquals(R.string.error_address_not_found, vm.uiState.value.errorRes)
        assertTrue(restaurants.created.isEmpty())
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun unavailableGeocoderShowsErrorAndCreatesNothing() {
        geocoder.result = GeocodeResult.Unavailable
        val vm = viewModel()
        vm.fillIn()
        vm.onSubmit()

        assertEquals(R.string.error_address_unavailable, vm.uiState.value.errorRes)
        assertTrue(restaurants.created.isEmpty())
    }

    @Test
    fun failedWriteShowsErrorAndRetryReusesTheSameRestaurantId() {
        restaurants.createResult = Outcome.Failure(AppError.NETWORK)
        val vm = viewModel()
        vm.fillIn()
        vm.onSubmit()

        assertEquals(R.string.error_network, vm.uiState.value.errorRes)

        restaurants.createResult = Outcome.Success(Unit)
        vm.onSubmit()

        assertEquals(2, restaurants.created.size)
        assertEquals(restaurants.created[0].id, restaurants.created[1].id)
        assertNull(vm.uiState.value.errorRes)
    }

    @Test
    fun signedOutMerchantCannotSubmit() {
        auth.signOut()
        val vm = viewModel()
        vm.fillIn()
        vm.onSubmit()

        assertEquals(R.string.error_invalid_profile, vm.uiState.value.errorRes)
        assertTrue(restaurants.created.isEmpty())
    }

    @Test
    fun fieldsAreCutToTheRuleLimits() {
        val vm = viewModel()
        vm.onNameChange("a".repeat(150))
        vm.onAddressChange("b".repeat(400))
        vm.onParkingInfoChange("c".repeat(250))
        vm.onOfferTextChange("d".repeat(250))

        val state = vm.uiState.value
        assertEquals(MerchantSignUpViewModel.MAX_NAME_LENGTH, state.name.length)
        assertEquals(MerchantSignUpViewModel.MAX_ADDRESS_LENGTH, state.address.length)
        assertEquals(MerchantSignUpViewModel.MAX_LINE_LENGTH, state.parkingInfo.length)
        assertEquals(MerchantSignUpViewModel.MAX_LINE_LENGTH, state.offerText.length)
    }

    @Test
    fun editingClearsTheError() {
        val vm = viewModel()
        vm.onSubmit()
        vm.onNameChange("Chez Marco")

        assertNull(vm.uiState.value.errorRes)
    }

    private companion object {
        const val LATITUDE = 45.7640
        const val LONGITUDE = 4.8357
    }
}
