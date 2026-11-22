package com.elotmanik.driverbreak.testing

import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.core.geo.Geo

/**
 * The Île-de-France fixtures (#69) and routes (#71), read from the test APK's assets,
 * and seeded into the Firestore emulator. TEST ONLY.
 */
object IdfFixtureSeed {

    /**
     * More than the 500 m search radius: every merchant the search could find from a
     * point, or that its geohash ranges could return, is within this distance.
     */
    const val SEED_MARGIN_METERS = 600.0

    val fixtures: IdfRouteFixtures by lazy {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun read(path: String) = assets.open(path).bufferedReader().use { it.readText() }
        IdfRouteFixtures(read(IdfRouteFixtures.MERCHANTS_PATH), read(IdfRouteFixtures.ROUTES_PATH))
    }

    /**
     * Writes every fixture merchant within [SEED_MARGIN_METERS] of one of [points],
     * whatever its status, with its fixture id, geohash and texts. For a search from
     * those points this is the same as seeding all 111. Returns the ids written.
     */
    fun seedAround(points: List<RoutePoint>): List<String> {
        val chosen = fixtures.restaurants.filter { restaurant ->
            points.any { point ->
                Geo.distanceMeters(
                    point.latitude,
                    point.longitude,
                    restaurant.location.geopoint.latitude,
                    restaurant.location.geopoint.longitude,
                ) <= SEED_MARGIN_METERS
            }
        }
        val written = mutableListOf<String>()
        try {
            for (restaurant in chosen) {
                // The ids are fixed: a run stopped before its clean-up would leave the document.
                EmulatorFirestoreAdmin.deleteRestaurant(restaurant.id)
                EmulatorFirestoreAdmin.createRestaurant(
                    SeedRestaurant(
                        id = restaurant.id,
                        name = restaurant.name,
                        latitude = restaurant.location.geopoint.latitude,
                        longitude = restaurant.location.geopoint.longitude,
                        geohash = restaurant.location.geohash,
                        offerText = restaurant.offerText,
                        parkingInfo = restaurant.parkingInfo,
                        offerActive = restaurant.offerActive,
                        validated = restaurant.validated,
                        ownerUid = restaurant.ownerUid,
                        address = restaurant.address,
                    ),
                )
                written += restaurant.id
            }
        } catch (failure: Throwable) {
            written.forEach(EmulatorFirestoreAdmin::deleteRestaurant)
            throw failure
        }
        return written
    }
}
