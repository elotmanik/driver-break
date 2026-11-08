package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.RestaurantLocation
import com.elotmanik.driverbreak.driver.search.Geo
import com.elotmanik.driverbreak.driver.search.PartnerSearch
import com.elotmanik.driverbreak.driver.search.PartnerSearchLimits
import com.elotmanik.driverbreak.driver.search.selectNearestPartner
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartnerSearchTest {

    @Test
    fun selectsTheNearestValidatedPartnerInsideTheBand() {
        val distances = mapOf(
            "too-close" to 199.9,
            "marco" to 300.0,
            "farther" to 450.0,
            "far-edge" to 500.0,
            "too-far" to 500.1,
            "pending" to 220.0,
            "offer-off" to 240.0,
        )
        val restaurants = distances.keys.map { id ->
            restaurant(
                id = id,
                validated = id != "pending",
                offerActive = id != "offer-off",
            )
        }

        val match = selectNearestPartner(restaurants) { distances.getValue(it.id) }

        assertEquals("marco", match?.id)
        assertEquals(300, match?.distanceMeters)
    }

    @Test
    fun includesTheEdgesOfTheBand() {
        val atMin = selectNearestPartner(listOf(restaurant("edge"))) { 200.0 }
        val atMax = selectNearestPartner(listOf(restaurant("edge"))) { 500.0 }

        assertEquals(200, atMin?.distanceMeters)
        assertEquals(500, atMax?.distanceMeters)
    }

    @Test
    fun anEqualDistanceKeepsTheLowerId() {
        val match = selectNearestPartner(listOf(restaurant("b"), restaurant("a"))) { 300.0 }

        assertEquals("a", match?.id)
    }

    @Test
    fun nothingInRangeReturnsNull() {
        val match = selectNearestPartner(
            listOf(restaurant("close"), restaurant("pending", validated = false)),
        ) { restaurant -> if (restaurant.id == "close") 50.0 else 250.0 }

        assertNull(match)
    }

    @Test
    fun queriesTheGeohashBoundsAndDropsPartnersOutsideTheBandOrTheRules() = runTest {
        val latitude = 45.75
        val longitude = 4.85
        val winner = placed("marco", latitude, longitude, northMeters = 300.0)
        val tooClose = placed("too-close", latitude, longitude, northMeters = 100.0)
        val farther = placed("farther", latitude, longitude, northMeters = 450.0)
        val tooFar = placed("too-far", latitude, longitude, northMeters = 800.0)
        val pending = placed("pending", latitude, longitude, eastMeters = 250.0, validated = false)
        val offerOff = placed("offer-off", latitude, longitude, eastMeters = -250.0, offerActive = false)
        val badHash = placed("bad-hash", latitude, longitude, northMeters = 250.0).let { restaurant ->
            restaurant.copy(location = restaurant.location.copy(geohash = "zzzzzzzzzz"))
        }
        val stored = listOf(winner, tooClose, farther, tooFar, pending, offerOff, badHash)
        val ranges = mutableListOf<Pair<String, String>>()
        val search = PartnerSearch { start, end ->
            ranges += start to end
            stored.filter { restaurant ->
                val hash = restaurant.location.geohash
                hash >= start && hash <= end
            }
        }

        val match = search.findNearest(latitude, longitude)

        assertEquals(
            Geo.geohashQueryBounds(latitude, longitude, PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS).toSet(),
            ranges.toSet(),
        )
        assertEquals("marco", match?.id)
        assertEquals("Chez Marco", match?.name)
    }

    private fun placed(
        id: String,
        latitude: Double,
        longitude: Double,
        northMeters: Double = 0.0,
        eastMeters: Double = 0.0,
        validated: Boolean = true,
        offerActive: Boolean = true,
    ): Restaurant {
        val (lat, lng) = Geo.offset(latitude, longitude, northMeters, eastMeters)
        return restaurant(
            id = id,
            latitude = lat,
            longitude = lng,
            geohash = Geo.geohashForLocation(lat, lng),
            validated = validated,
            offerActive = offerActive,
            name = if (id == "marco") "Chez Marco" else id,
        )
    }

    private fun restaurant(
        id: String,
        latitude: Double = 0.0,
        longitude: Double = 0.0,
        geohash: String = "u09tvw0f",
        validated: Boolean = true,
        offerActive: Boolean = true,
        name: String = id,
    ) = Restaurant(
        id = id,
        ownerUid = "merchant",
        name = name,
        address = "1 rue Test",
        location = RestaurantLocation(GeoPoint(latitude, longitude), geohash),
        parkingInfo = "stationnement souvent disponible",
        offerText = "sandwich et boisson à 7 euros",
        offerActive = offerActive,
        validated = validated,
        createdAt = null,
    )
}
