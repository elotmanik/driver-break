package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.RestaurantLocation
import com.google.firebase.firestore.GeoPoint
import org.json.JSONObject

/**
 * The fictional Île-de-France merchants (#69) and the drives generated over them
 * (`fixtures/generate-routes.mjs`, #71). TEST ONLY.
 *
 * Gradle copies `fixtures/ile-de-france-merchants/merchants.json` and
 * `fixtures/ile-de-france-routes/routes.json` to [MERCHANTS_PATH] and [ROUTES_PATH]:
 * resources for the JVM unit tests, assets of the test APK for instrumented tests.
 */
class IdfRouteFixtures(merchantsJson: String, routesJson: String) {

    /** Every merchant, as the `restaurants` documents the seed writes. */
    val restaurants: List<Restaurant>

    /** The city of each merchant (`extras.city`). Not in Firestore: the app never sees it. */
    val cityOf: Map<String, String>

    val routes: List<FixtureRoute>

    /** The app constants the generator built the routes around. */
    val appConstants: Map<String, Double>

    /** Merchants the generator picked: the isolated one, the ineligible ones alone in the band. */
    val facts: Map<String, String>

    init {
        val merchants = JSONObject(merchantsJson).getJSONArray("restaurants")
        val restaurantList = mutableListOf<Restaurant>()
        val cities = mutableMapOf<String, String>()
        for (i in 0 until merchants.length()) {
            val entry = merchants.getJSONObject(i)
            val r = entry.getJSONObject("restaurant")
            val location = r.getJSONObject("location")
            val geopoint = location.getJSONObject("geopoint")
            restaurantList += Restaurant(
                id = r.getString("id"),
                ownerUid = r.getString("ownerUid"),
                name = r.getString("name"),
                address = r.getString("address"),
                location = RestaurantLocation(
                    geopoint = GeoPoint(geopoint.getDouble("latitude"), geopoint.getDouble("longitude")),
                    geohash = location.getString("geohash"),
                ),
                parkingInfo = r.getString("parkingInfo"),
                offerText = r.getString("offerText"),
                offerActive = r.getBoolean("offerActive"),
                validated = r.getBoolean("validated"),
                createdAt = null,
            )
            cities[r.getString("id")] = entry.getJSONObject("extras").getString("city")
        }
        restaurants = restaurantList
        cityOf = cities

        val root = JSONObject(routesJson)
        val constants = root.getJSONObject("appConstants")
        appConstants = constants.keys().asSequence().associateWith { constants.getDouble(it) }
        val factsJson = root.getJSONObject("facts")
        facts = factsJson.keys().asSequence().associateWith { factsJson.get(it).toString() }
        val routeArray = root.getJSONArray("routes")
        routes = (0 until routeArray.length()).map { i ->
            val route = routeArray.getJSONObject(i)
            val points = route.getJSONArray("points")
            FixtureRoute(
                name = route.getString("name"),
                description = route.getString("description"),
                points = (0 until points.length()).map { k -> points.getJSONObject(k).toRoutePoint() },
            )
        }
    }

    fun route(name: String): FixtureRoute = routes.firstOrNull { it.name == name } ?: error("No route $name")

    fun restaurant(id: String): Restaurant = restaurants.firstOrNull { it.id == id } ?: error("No merchant $id")

    private fun JSONObject.toRoutePoint(): RoutePoint {
        val expected = optJSONObject("expectedPartner")
        return RoutePoint(
            index = getInt("index"),
            label = optString("label").takeIf { it.isNotEmpty() },
            atMillis = getLong("atMillis"),
            fixedAtMillis = if (has("fixedAtMillis")) getLong("fixedAtMillis") else getLong("atMillis"),
            latitude = getDouble("latitude"),
            longitude = getDouble("longitude"),
            speedMetersPerSecond = getDouble("speedMetersPerSecond").toFloat(),
            expectedPartner = expected?.let { ExpectedPartner(it.getString("id"), it.getInt("distanceMeters")) },
        )
    }

    companion object {
        const val MERCHANTS_PATH = "fixtures/ile-de-france/merchants.json"
        const val ROUTES_PATH = "fixtures/ile-de-france/routes.json"
    }
}

data class FixtureRoute(
    val name: String,
    val description: String,
    val points: List<RoutePoint>,
) {
    fun point(label: String): RoutePoint = points.firstOrNull { it.label == label } ?: error("No point $label in $name")

    /** The points from the first one up to and including [label]. */
    fun until(label: String): List<RoutePoint> = points.subList(0, point(label).index + 1)

    /** The points after [label], up to and including [last] (the end of the route by default). */
    fun after(label: String, last: String? = null): List<RoutePoint> =
        points.subList(point(label).index + 1, last?.let { point(it).index + 1 } ?: points.size)
}

/**
 * One fix, in delivery order. [atMillis] is when it is delivered, [fixedAtMillis] when the
 * device fixed it (earlier for a late or cached fix). Both count from the start of the drive.
 */
data class RoutePoint(
    val index: Int,
    val label: String?,
    val atMillis: Long,
    val fixedAtMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val speedMetersPerSecond: Float,
    /** What a search from this point returns, from the fixtures alone. Null: nobody 200 to 500 m away. */
    val expectedPartner: ExpectedPartner?,
)

data class ExpectedPartner(val id: String, val distanceMeters: Int)
