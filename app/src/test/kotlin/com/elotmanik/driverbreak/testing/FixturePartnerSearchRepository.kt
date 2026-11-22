package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository

/**
 * The app's partner search over an in-memory `restaurants` collection, with no network.
 *
 * Runs the real [PartnerSearch]: one range query per geohash bound, then the exact
 * 200 to 500 meter band. Each range query is answered like the Firestore one,
 * `validated == true`, `offerActive == true` and `location.geohash` between the bounds.
 */
class FixturePartnerSearchRepository(private val restaurants: List<Restaurant>) : PartnerSearchRepository {
    /** Every position searched from, in order. */
    val requests = mutableListOf<Pair<Double, Double>>()

    private val search = PartnerSearch { start, end ->
        restaurants.filter { restaurant ->
            restaurant.validated &&
                restaurant.offerActive &&
                restaurant.location.geohash >= start &&
                restaurant.location.geohash <= end
        }
    }

    override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> {
        requests += latitude to longitude
        return Outcome.Success(search.findNearest(latitude, longitude))
    }
}
