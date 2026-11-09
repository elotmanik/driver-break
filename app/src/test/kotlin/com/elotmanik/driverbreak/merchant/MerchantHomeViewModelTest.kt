package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.RestaurantLocation
import com.elotmanik.driverbreak.merchant.home.MerchantHomeUiState
import com.elotmanik.driverbreak.merchant.home.MerchantHomeViewModel
import com.elotmanik.driverbreak.merchant.restaurant.OwnRestaurantState
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.restaurant.ownRestaurantStateOf
import com.elotmanik.driverbreak.merchant.restaurant.restaurantDocument
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.FakeMerchantRestaurantRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MerchantHomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser(UID, "marco@example.com", displayName = null))
    private val restaurants = FakeMerchantRestaurantRepository()

    private fun MerchantHomeViewModel.collected(): MerchantHomeUiState = uiState.value

    private fun runWithViewModel(block: suspend TestScope.(MerchantHomeViewModel) -> Unit) = runTest {
        val vm = MerchantHomeViewModel(auth, restaurants)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        block(vm)
    }

    @Test
    fun merchantWithoutRestaurantSeesTheSignUp() = runWithViewModel { vm ->
        assertEquals(MerchantHomeUiState.SignUp, vm.collected())
    }

    @Test
    fun loadingUntilTheServerAnswers() = runWithViewModel { vm ->
        restaurants.states.value = mapOf(UID to OwnRestaurantState.Loading)

        assertEquals(MerchantHomeUiState.Loading, vm.collected())
    }

    @Test
    fun newRestaurantShowsAsPending() = runWithViewModel { vm ->
        restaurants.states.value = mapOf(UID to OwnRestaurantState.Loaded(restaurant(validated = false)))

        assertEquals(MerchantHomeUiState.Pending("Chez Marco", ADDRESS), vm.collected())
    }

    @Test
    fun validatedRestaurantShowsAsValidated() = runWithViewModel { vm ->
        restaurants.states.value = mapOf(UID to OwnRestaurantState.Loaded(restaurant(validated = false)))
        restaurants.states.value = mapOf(UID to OwnRestaurantState.Loaded(restaurant(validated = true)))

        assertEquals(MerchantHomeUiState.Validated("Chez Marco", ADDRESS, offerActive = true), vm.collected())
    }

    @Test
    fun failureShowsMessageAndRetryListensAgain() = runWithViewModel { vm ->
        restaurants.states.value = mapOf(UID to OwnRestaurantState.Failed(AppError.NETWORK))
        assertEquals(MerchantHomeUiState.Failed(R.string.error_network), vm.collected())

        restaurants.states.value = emptyMap()
        vm.onRetry()

        assertEquals(MerchantHomeUiState.SignUp, vm.collected())
    }

    @Test
    fun emptyCacheIsNotTakenAsNoRestaurant() {
        assertEquals(OwnRestaurantState.Loading, ownRestaurantStateOf(fromCache = true, documents = emptyList()))
        assertEquals(OwnRestaurantState.None, ownRestaurantStateOf(fromCache = false, documents = emptyList()))
    }

    @Test
    fun unreadableRestaurantIsAFailure() {
        val state = ownRestaurantStateOf(fromCache = false, documents = listOf(mapOf("name" to "Chez Marco")))

        assertEquals(OwnRestaurantState.Failed(AppError.UNKNOWN), state)
    }

    @Test
    fun newRestaurantDocumentStartsUnvalidatedWithAGeohash() {
        val draft = RestaurantDraft(
            name = "Chez Marco",
            address = ADDRESS,
            latitude = 45.764,
            longitude = 4.8357,
            parkingInfo = "stationnement souvent disponible",
            offerText = "",
            offerActive = true,
        )

        val document = restaurantDocument("r1", UID, draft)

        assertEquals(false, document["validated"])
        assertEquals("r1", document["id"])
        assertEquals(UID, document["ownerUid"])
        val location = document["location"] as Map<*, *>
        assertEquals(GeoPoint(45.764, 4.8357), location["geopoint"])
        assertEquals(Geo.geohashForLocation(45.764, 4.8357), location["geohash"])
        assertTrue(document.containsKey("createdAt"))
        assertEquals(
            setOf(
                "id", "ownerUid", "name", "address", "location", "parkingInfo",
                "offerText", "offerActive", "validated", "createdAt",
            ),
            document.keys,
        )
        assertFalse(document.containsKey("unknown"))
    }

    private fun restaurant(validated: Boolean) = Restaurant(
        id = "r1",
        ownerUid = UID,
        name = "Chez Marco",
        address = ADDRESS,
        location = RestaurantLocation(GeoPoint(45.764, 4.8357), "u05kq"),
        parkingInfo = "",
        offerText = "",
        offerActive = true,
        validated = validated,
        createdAt = null,
    )

    private companion object {
        const val UID = "merchant-1"
        const val ADDRESS = "12 rue de la République, Lyon"
    }
}
