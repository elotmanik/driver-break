package com.elotmanik.driverbreak.driver.search

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geohash encoding and the GeoFire query bounds.
 *
 * Firestore has no geo query. A circle is covered by one or more geohash
 * ranges, then the exact distance is applied to the documents those ranges
 * return. The bounds follow the GeoFire algorithm so a partner inside the
 * radius is not missed when its geohash sits in a neighbouring cell.
 */
internal object Geo {

    const val GEOHASH_PRECISION = 10

    private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"
    private const val EARTH_MERI_CIRCUMFERENCE = 40_007_860.0
    private const val METERS_PER_DEGREE_LATITUDE = 110_574.0
    private const val BITS_PER_CHAR = 5
    private const val MAXIMUM_BITS_PRECISION = 22 * BITS_PER_CHAR
    private const val EARTH_EQ_RADIUS = 6_378_137.0
    private const val E2 = 0.00669447819799
    private const val EPSILON = 1e-12
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun geohashForLocation(
        latitude: Double,
        longitude: Double,
        precision: Int = GEOHASH_PRECISION,
    ): String {
        require(precision in 1..22)
        var hash = ""
        var hashValue = 0
        var bits = 0
        var encodeLongitude = true
        var latitudeMin = -90.0
        var latitudeMax = 90.0
        var longitudeMin = -180.0
        var longitudeMax = 180.0
        while (hash.length < precision) {
            val value = if (encodeLongitude) longitude else latitude
            val rangeMin = if (encodeLongitude) longitudeMin else latitudeMin
            val rangeMax = if (encodeLongitude) longitudeMax else latitudeMax
            val mid = (rangeMin + rangeMax) / 2.0
            if (value > mid) {
                hashValue = (hashValue shl 1) or 1
                if (encodeLongitude) longitudeMin = mid else latitudeMin = mid
            } else {
                hashValue = hashValue shl 1
                if (encodeLongitude) longitudeMax = mid else latitudeMax = mid
            }
            encodeLongitude = !encodeLongitude
            if (bits < 4) {
                bits++
            } else {
                bits = 0
                hash += BASE32[hashValue]
                hashValue = 0
            }
        }
        return hash
    }

    /**
     * Ranges that together contain every geohash within [radiusMeters] of the
     * point. Each pair is an inclusive start and an exclusive-style end: a
     * stored geohash, which is longer than the bound, matches when it is
     * `>= start` and `<= end`.
     */
    fun geohashQueryBounds(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double,
    ): List<Pair<String, String>> {
        if (!isValidCoordinate(latitude, longitude) || radiusMeters <= 0.0) return emptyList()
        val queryBits = max(1, boundingBoxBits(latitude, longitude, radiusMeters))
        val precision = ceil(queryBits / BITS_PER_CHAR.toDouble()).toInt()
        val queries = boundingBoxCoordinates(latitude, longitude, radiusMeters).map { (lat, lng) ->
            geohashQuery(geohashForLocation(lat, lng, precision), queryBits)
        }
        return queries.distinct()
    }

    /** Haversine distance in meters. */
    fun distanceMeters(
        latitude1: Double,
        longitude1: Double,
        latitude2: Double,
        longitude2: Double,
    ): Double {
        val latitudeDelta = (latitude2 - latitude1) * PI / 180.0
        val longitudeDelta = (longitude2 - longitude1) * PI / 180.0
        val a = sin(latitudeDelta / 2) * sin(latitudeDelta / 2) +
            cos(latitude1 * PI / 180.0) * cos(latitude2 * PI / 180.0) *
            sin(longitudeDelta / 2) * sin(longitudeDelta / 2)
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** A point [northMeters] north and [eastMeters] east of the origin. */
    fun offset(
        latitude: Double,
        longitude: Double,
        northMeters: Double,
        eastMeters: Double,
    ): Pair<Double, Double> {
        val latitudeOut = (latitude + northMeters / METERS_PER_DEGREE_LATITUDE).coerceIn(-90.0, 90.0)
        val longitudeOut = wrapLongitude(longitude + metersToLongitudeDegrees(eastMeters, latitude))
        return latitudeOut to longitudeOut
    }

    private fun isValidCoordinate(latitude: Double, longitude: Double): Boolean =
        latitude in -90.0..90.0 && longitude in -180.0..180.0

    private fun geohashQuery(geohash: String, bits: Int): Pair<String, String> {
        val precision = ceil(bits / BITS_PER_CHAR.toDouble()).toInt()
        if (geohash.length < precision) return geohash to geohash + "~"
        val trimmed = geohash.substring(0, precision)
        val base = trimmed.substring(0, trimmed.length - 1)
        val lastValue = BASE32.indexOf(trimmed.last())
        val significantBits = bits - base.length * BITS_PER_CHAR
        val unusedBits = BITS_PER_CHAR - significantBits
        val startValue = (lastValue shr unusedBits) shl unusedBits
        val endValue = startValue + (1 shl unusedBits)
        return if (endValue > 31) {
            base + BASE32[startValue] to base + "~"
        } else {
            base + BASE32[startValue] to base + BASE32[endValue]
        }
    }

    private fun boundingBoxBits(latitude: Double, longitude: Double, size: Double): Int {
        val latitudeDelta = size / METERS_PER_DEGREE_LATITUDE
        val latitudeNorth = min(90.0, latitude + latitudeDelta)
        val latitudeSouth = max(-90.0, latitude - latitudeDelta)
        val bitsLatitude = floor(latitudeBitsForResolution(size)).toInt() * 2
        val bitsNorth = floor(longitudeBitsForResolution(size, latitudeNorth)).toInt() * 2 - 1
        val bitsSouth = floor(longitudeBitsForResolution(size, latitudeSouth)).toInt() * 2 - 1
        return min(min(bitsLatitude, bitsNorth), min(bitsSouth, MAXIMUM_BITS_PRECISION))
    }

    private fun boundingBoxCoordinates(
        latitude: Double,
        longitude: Double,
        radius: Double,
    ): List<Pair<Double, Double>> {
        val latitudeDelta = radius / METERS_PER_DEGREE_LATITUDE
        val latitudeNorth = min(90.0, latitude + latitudeDelta)
        val latitudeSouth = max(-90.0, latitude - latitudeDelta)
        val longitudeDelta = max(
            metersToLongitudeDegrees(radius, latitudeNorth),
            metersToLongitudeDegrees(radius, latitudeSouth),
        )
        return listOf(
            latitude to longitude,
            latitude to wrapLongitude(longitude - longitudeDelta),
            latitude to wrapLongitude(longitude + longitudeDelta),
            latitudeNorth to longitude,
            latitudeNorth to wrapLongitude(longitude - longitudeDelta),
            latitudeNorth to wrapLongitude(longitude + longitudeDelta),
            latitudeSouth to longitude,
            latitudeSouth to wrapLongitude(longitude - longitudeDelta),
            latitudeSouth to wrapLongitude(longitude + longitudeDelta),
        )
    }

    private fun metersToLongitudeDegrees(distance: Double, latitude: Double): Double {
        val radians = latitude * PI / 180.0
        val numerator = cos(radians) * EARTH_EQ_RADIUS * PI / 180.0
        val denominator = 1 / sqrt(1 - E2 * sin(radians) * sin(radians))
        val delta = numerator * denominator
        if (delta < EPSILON) return if (distance > 0) 360.0 else 0.0
        return min(360.0, distance / delta)
    }

    private fun longitudeBitsForResolution(resolution: Double, latitude: Double): Double {
        val degrees = metersToLongitudeDegrees(resolution, latitude)
        return if (abs(degrees) > 0.000001) max(1.0, log2(360.0 / degrees)) else 1.0
    }

    private fun latitudeBitsForResolution(resolution: Double): Double =
        min(log2(EARTH_MERI_CIRCUMFERENCE / 2 / resolution), MAXIMUM_BITS_PRECISION.toDouble())

    private fun wrapLongitude(longitude: Double): Double {
        if (longitude in -180.0..180.0) return longitude
        val adjusted = longitude + 180.0
        return if (adjusted > 0) (adjusted % 360.0) - 180.0 else 180.0 - (-adjusted % 360.0)
    }

    private fun log2(value: Double): Double = ln(value) / ln(2.0)
}
