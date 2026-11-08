package com.elotmanik.driverbreak.driver.search

import com.elotmanik.driverbreak.core.model.Restaurant
import kotlin.math.roundToInt

/**
 * Picks the nearest restaurant in the 200 to 500 meter band.
 *
 * Both ends are included. A restaurant must be validated and have an active
 * offer. The caller already limited the list with a geohash query; this is
 * the exact distance check the geohash cells cannot express.
 */
internal fun selectNearestPartner(
    restaurants: Iterable<Restaurant>,
    distanceMeters: (Restaurant) -> Double,
): PartnerMatch? {
    var best: Restaurant? = null
    var bestDistance = Double.POSITIVE_INFINITY
    for (restaurant in restaurants) {
        if (!restaurant.validated || !restaurant.offerActive) continue
        val distance = distanceMeters(restaurant)
        if (distance < PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS) continue
        if (distance > PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS) continue
        val current = best
        val closer = distance < bestDistance
        val sameDistancePreferredId = distance == bestDistance && current != null && restaurant.id < current.id
        if (current == null || closer || sameDistancePreferredId) {
            best = restaurant
            bestDistance = distance
        }
    }
    val chosen = best ?: return null
    return PartnerMatch(
        id = chosen.id,
        name = chosen.name,
        distanceMeters = bestDistance.roundToInt(),
        offerText = chosen.offerText,
        parkingInfo = chosen.parkingInfo,
        latitude = chosen.location.geopoint.latitude,
        longitude = chosen.location.geopoint.longitude,
    )
}
