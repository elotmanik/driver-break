package com.elotmanik.driverbreak.driver.search

import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.core.model.Restaurant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Runs one geohash range query per bound, then keeps the nearest partner in
 * the 200 to 500 meter band.
 *
 * [queryRange] must itself filter on `validated == true` and
 * `offerActive == true`. A driver query without those filters is rejected
 * by the security rules, and a geohash alone would also return restaurants
 * the driver must not see.
 */
internal class PartnerSearch(
    private val queryRange: suspend (start: String, end: String) -> List<Restaurant>,
) {
    suspend fun findNearest(latitude: Double, longitude: Double): PartnerMatch? {
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        val bounds = Geo.geohashQueryBounds(
            latitude,
            longitude,
            PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS,
        )
        if (bounds.isEmpty()) return null
        val batches = coroutineScope {
            bounds.map { (start, end) ->
                async { queryRange(start, end) }
            }.awaitAll()
        }
        val byId = linkedMapOf<String, Restaurant>()
        for (batch in batches) {
            for (restaurant in batch) {
                byId.putIfAbsent(restaurant.id, restaurant)
            }
        }
        return selectNearestPartner(byId.values) { restaurant ->
            Geo.distanceMeters(
                latitude,
                longitude,
                restaurant.location.geopoint.latitude,
                restaurant.location.geopoint.longitude,
            )
        }
    }
}
