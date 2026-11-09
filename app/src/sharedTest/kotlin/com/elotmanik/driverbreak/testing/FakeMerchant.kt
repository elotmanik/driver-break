package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.merchant.restaurant.MerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.restaurant.OwnRestaurantState
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.signup.AddressGeocoder
import com.elotmanik.driverbreak.merchant.signup.GeocodeResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Answers every address with [result], and records the addresses it was asked. */
class FakeAddressGeocoder(var result: GeocodeResult) : AddressGeocoder {
    val requests = mutableListOf<String>()

    override suspend fun locate(address: String): GeocodeResult {
        requests += address
        return result
    }
}

class FakeMerchantRestaurantRepository : MerchantRestaurantRepository {
    val states = MutableStateFlow<Map<String, OwnRestaurantState>>(emptyMap())
    var createResult: Outcome<Unit> = Outcome.Success(Unit)
    val created = mutableListOf<CreatedRestaurant>()
    private var nextId = 0

    override fun observeOwnRestaurant(ownerUid: String): Flow<OwnRestaurantState> =
        states.map { it[ownerUid] ?: OwnRestaurantState.None }

    override fun newRestaurantId(): String = "restaurant-${nextId++}"

    override suspend fun createRestaurant(
        restaurantId: String,
        ownerUid: String,
        draft: RestaurantDraft,
    ): Outcome<Unit> {
        created += CreatedRestaurant(restaurantId, ownerUid, draft)
        return createResult
    }

    data class CreatedRestaurant(val id: String, val ownerUid: String, val draft: RestaurantDraft)
}
