package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.core.firebase.FirebaseSetup
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Writes restaurant documents through the Firestore emulator's REST API as
 * `Bearer owner`, which skips security rules.
 *
 * The client cannot create a validated restaurant: merchants always start
 * unvalidated, and the admin role cannot be chosen in the app. This helper
 * lives in the test source set and talks only to the emulator host.
 */
object EmulatorFirestoreAdmin {

    fun createRestaurant(restaurant: SeedRestaurant) {
        val url = "$base/restaurants?documentId=${restaurant.id}"
        val response = request("POST", url, restaurantBody(restaurant))
        check(response.code == HttpURLConnection.HTTP_OK) {
            "Seeding ${restaurant.id} failed: HTTP ${response.code} ${response.body}"
        }
    }

    /** Sets `validated`, as the admin does from the Firebase console. */
    fun setRestaurantValidated(id: String, validated: Boolean) {
        val url = "$base/restaurants/$id?updateMask.fieldPaths=validated&currentDocument.exists=true"
        val body = JSONObject()
            .put("fields", JSONObject().put("validated", JSONObject().put("booleanValue", validated)))
            .toString()
        val response = request("PATCH", url, body)
        check(response.code == HttpURLConnection.HTTP_OK) {
            "Validating $id failed: HTTP ${response.code} ${response.body}"
        }
    }

    fun deleteRestaurant(id: String) {
        val response = request("DELETE", "$base/restaurants/$id", body = null)
        check(response.code == HttpURLConnection.HTTP_OK || response.code == HttpURLConnection.HTTP_NOT_FOUND) {
            "Deleting $id failed: HTTP ${response.code} ${response.body}"
        }
    }

    /** Writes a visit the way the scan function does: the Admin API, past the rules. */
    fun createVisit(visit: SeedVisit) {
        val fields = JSONObject()
            .put("id", stringValue(visit.id))
            .put("driverUid", stringValue(visit.driverUid))
            .put("restaurantId", stringValue(visit.restaurantId))
            .put("scannedAt", JSONObject().put("timestampValue", "2026-06-01T12:00:00Z"))
            .put("scannedByUid", stringValue(visit.scannedByUid))
        val response = request("POST", "$base/visits?documentId=${visit.id}", JSONObject().put("fields", fields).toString())
        check(response.code == HttpURLConnection.HTTP_OK) {
            "Seeding visit ${visit.id} failed: HTTP ${response.code} ${response.body}"
        }
    }

    /** Writes a user document the client is not allowed to shape, such as a driver's qrToken. */
    fun createUser(uid: String, role: String, qrToken: String? = null) {
        val fields = JSONObject()
            .put("uid", stringValue(uid))
            .put("role", stringValue(role))
            .put("name", stringValue("Test $role"))
            .put("email", stringValue("$uid@example.com"))
            .put("createdAt", JSONObject().put("timestampValue", "2026-01-01T00:00:00Z"))
        if (qrToken != null) fields.put("qrToken", stringValue(qrToken))
        val response = request("POST", "$base/users?documentId=$uid", JSONObject().put("fields", fields).toString())
        check(response.code == HttpURLConnection.HTTP_OK) {
            "Seeding user $uid failed: HTTP ${response.code} ${response.body}"
        }
    }

    fun deleteUser(uid: String) {
        val response = request("DELETE", "$base/users/$uid", body = null)
        check(response.code == HttpURLConnection.HTTP_OK || response.code == HttpURLConnection.HTTP_NOT_FOUND) {
            "Deleting user $uid failed: HTTP ${response.code} ${response.body}"
        }
    }

    /** Every visit document, read as the emulator owner so the test can check what the function wrote. */
    fun listVisits(): List<RemoteVisit> {
        val response = request("GET", "$base/visits", body = null)
        check(response.code == HttpURLConnection.HTTP_OK) {
            "Listing visits failed: HTTP ${response.code} ${response.body}"
        }
        if (response.body.isBlank()) return emptyList()
        val documents = JSONObject(response.body).optJSONArray("documents") ?: return emptyList()
        return (0 until documents.length()).map { index ->
            val document = documents.getJSONObject(index)
            val fields = document.getJSONObject("fields")
            RemoteVisit(
                id = fields.getJSONObject("id").getString("stringValue"),
                driverUid = fields.getJSONObject("driverUid").getString("stringValue"),
                restaurantId = fields.getJSONObject("restaurantId").getString("stringValue"),
                scannedByUid = fields.getJSONObject("scannedByUid").getString("stringValue"),
                hasScannedAt = fields.has("scannedAt"),
            )
        }
    }

    fun deleteVisit(id: String) {
        val response = request("DELETE", "$base/visits/$id", body = null)
        check(response.code == HttpURLConnection.HTTP_OK || response.code == HttpURLConnection.HTTP_NOT_FOUND) {
            "Deleting visit $id failed: HTTP ${response.code} ${response.body}"
        }
    }

    private val base: String
        get() = "http://${BuildConfig.FIREBASE_EMULATOR_HOST}:${FirebaseSetup.FIRESTORE_EMULATOR_PORT}" +
            "/v1/projects/${FirebaseSetup.DEMO_PROJECT_ID}/databases/(default)/documents"

    private fun restaurantBody(restaurant: SeedRestaurant): String {
        val fields = JSONObject()
            .put("id", stringValue(restaurant.id))
            .put("ownerUid", stringValue(restaurant.ownerUid))
            .put("name", stringValue(restaurant.name))
            .put("address", stringValue(restaurant.address))
            .put(
                "location",
                JSONObject().put(
                    "mapValue",
                    JSONObject().put(
                        "fields",
                        JSONObject()
                            .put(
                                "geopoint",
                                JSONObject().put(
                                    "geoPointValue",
                                    JSONObject()
                                        .put("latitude", restaurant.latitude)
                                        .put("longitude", restaurant.longitude),
                                ),
                            )
                            .put("geohash", stringValue(restaurant.geohash)),
                    ),
                ),
            )
            .put("parkingInfo", stringValue(restaurant.parkingInfo))
            .put("offerText", stringValue(restaurant.offerText))
            .put("offerActive", JSONObject().put("booleanValue", restaurant.offerActive))
            .put("validated", JSONObject().put("booleanValue", restaurant.validated))
            .put("createdAt", JSONObject().put("timestampValue", "2026-01-01T00:00:00Z"))
        return JSONObject().put("fields", fields).toString()
    }

    private fun stringValue(value: String): JSONObject = JSONObject().put("stringValue", value)

    private fun request(method: String, url: String, body: String?): HttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            setRequestProperty("Authorization", "Bearer owner")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        return try {
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            HttpResponse(code, text)
        } finally {
            connection.disconnect()
        }
    }

    private data class HttpResponse(val code: Int, val body: String)

    private const val TIMEOUT_MILLIS = 20_000
}

/** A restaurant document written straight into the emulator. */
data class SeedRestaurant(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val geohash: String,
    val offerText: String,
    val parkingInfo: String = "stationnement souvent disponible",
    val offerActive: Boolean = true,
    val validated: Boolean = true,
    val ownerUid: String = "merchant-seed",
    val address: String = "1 rue du Test",
)

/** A visit document read back from the emulator. */
data class RemoteVisit(
    val id: String,
    val driverUid: String,
    val restaurantId: String,
    val scannedByUid: String,
    val hasScannedAt: Boolean,
)

/** A visit document written straight into the emulator. */
data class SeedVisit(
    val id: String,
    val restaurantId: String,
    val driverUid: String = "driver-seed",
    val scannedByUid: String = "merchant-seed",
)
