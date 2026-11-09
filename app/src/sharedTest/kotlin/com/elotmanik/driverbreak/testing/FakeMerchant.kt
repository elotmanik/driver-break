package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.merchant.restaurant.MerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.signup.AddressGeocoder
import com.elotmanik.driverbreak.merchant.signup.GeocodeResult

/** Answers every address with [result], and records the addresses it was asked. */
class FakeAddressGeocoder(var result: GeocodeResult) : AddressGeocoder {
    val requests = mutableListOf<String>()

    override suspend fun locate(address: String): GeocodeResult {
        requests += address
        return result
    }
}

class FakeMerchantRestaurantRepository : MerchantRestaurantRepository {
    var createResult: Outcome<Unit> = Outcome.Success(Unit)
    val created = mutableListOf<CreatedRestaurant>()
    private var nextId = 0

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
