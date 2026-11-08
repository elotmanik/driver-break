package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.driver.search.Geo
import com.elotmanik.driverbreak.driver.search.PartnerSearchLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class GeoTest {

    @Test
    fun geohashMatchesTheKnownExample() {
        assertEquals("u4pruydqqvj", Geo.geohashForLocation(57.64911, 10.40744, precision = 11))
    }

    @Test
    fun geohashOfAParisPointIsStable() {
        assertEquals("u09wj038jx", Geo.geohashForLocation(48.8686, 2.3314))
    }

    @Test
    fun distanceOfOneDegreeOfLongitudeAtTheEquatorIsAbout111Kilometres() {
        val meters = Geo.distanceMeters(0.0, 0.0, 0.0, 1.0)
        assertTrue("was $meters", meters in 111_000.0..111_400.0)
    }

    @Test
    fun queryBoundsCoverTheSearchBandAndNotAHashFromAnotherRegion() {
        val latitude = 45.75
        val longitude = 4.85
        val bounds = Geo.geohashQueryBounds(latitude, longitude, PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS)
        assertTrue(bounds.isNotEmpty())

        for (bearing in 0 until 360 step 45) {
            for (meters in listOf(0.0, 200.0, 400.0, 500.0)) {
                val radians = Math.toRadians(bearing.toDouble())
                val (lat, lng) = Geo.offset(
                    latitude,
                    longitude,
                    northMeters = cos(radians) * meters,
                    eastMeters = sin(radians) * meters,
                )
                val hash = Geo.geohashForLocation(lat, lng)
                assertTrue(
                    "missing $hash at $meters m bearing $bearing",
                    bounds.any { (start, end) -> hash >= start && hash <= end },
                )
            }
        }

        assertTrue(bounds.none { (start, end) -> "zzzzzzzzzz" >= start && "zzzzzzzzzz" <= end })
    }
}
