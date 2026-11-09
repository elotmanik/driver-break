package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.RestaurantLocation
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardRepository
import com.elotmanik.driverbreak.merchant.dashboard.MerchantRestaurantsState
import com.elotmanik.driverbreak.merchant.home.MerchantHomeUiState
import com.elotmanik.driverbreak.merchant.home.MerchantHomeViewModel
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.restaurant.restaurantDocument
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MerchantHomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser(UID, "marco@example.com", displayName = null))
    private val restaurants = FakeRestaurantsSource()

    private fun runWithViewModel(block: suspend TestScope.(MerchantHomeViewModel) -> Unit) = runTest {
        val vm = MerchantHomeViewModel(auth, restaurants)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        block(vm)
    }

    @Test
    fun merchantWithoutRestaurantSeesTheSignUp() = runWithViewModel { vm ->
        restaurants.state.value = MerchantRestaurantsState.Empty

        assertEquals(MerchantHomeUiState.SignUp, vm.uiState.value)
    }

    @Test
    fun loadingUntilTheServerAnswers() = runWithViewModel { vm ->
        assertEquals(MerchantHomeUiState.Loading, vm.uiState.value)
    }

    @Test
    fun pendingRestaurantOpensTheDashboard() = runWithViewModel { vm ->
        restaurants.state.value = MerchantRestaurantsState.Empty
        restaurants.state.value = MerchantRestaurantsState.Loaded(listOf(restaurant(validated = false)))

        assertEquals(MerchantHomeUiState.Dashboard, vm.uiState.value)
    }

    @Test
    fun validatedRestaurantStaysOnTheDashboard() = runWithViewModel { vm ->
        restaurants.state.value = MerchantRestaurantsState.Loaded(listOf(restaurant(validated = false)))
        restaurants.state.value = MerchantRestaurantsState.Loaded(listOf(restaurant(validated = true)))

        assertEquals(MerchantHomeUiState.Dashboard, vm.uiState.value)
    }

    @Test
    fun failureShowsMessageAndRetryListensAgain() = runWithViewModel { vm ->
        restaurants.state.value = MerchantRestaurantsState.Failed(AppError.NETWORK)
        assertEquals(MerchantHomeUiState.Failed(R.string.error_network), vm.uiState.value)

        restaurants.state.value = MerchantRestaurantsState.Empty
        vm.onRetry()

        assertEquals(MerchantHomeUiState.SignUp, vm.uiState.value)
        assertEquals(2, restaurants.observations)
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
        assertEquals(
            setOf(
                "id", "ownerUid", "name", "address", "location", "parkingInfo",
                "offerText", "offerActive", "validated", "createdAt",
            ),
            document.keys,
        )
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

    /** Only the listener matters to the home; the dashboard's writes are not used. */
    private class FakeRestaurantsSource : MerchantDashboardRepository {
        val state = MutableStateFlow<MerchantRestaurantsState>(MerchantRestaurantsState.Loading)
        var observations = 0

        override fun observeRestaurants(ownerUid: String): Flow<MerchantRestaurantsState> {
            observations++
            return state.map { it }
        }

        override suspend fun setOfferActive(restaurantId: String, active: Boolean): Outcome<Unit> =
            Outcome.Failure(AppError.UNKNOWN)

        override suspend fun setOfferText(restaurantId: String, offerText: String): Outcome<Unit> =
            Outcome.Failure(AppError.UNKNOWN)

        override suspend fun countVisits(restaurantId: String): Outcome<Long> = Outcome.Failure(AppError.UNKNOWN)
    }

    private companion object {
        const val UID = "merchant-1"
        const val ADDRESS = "12 rue de la République, Lyon"
    }
}
