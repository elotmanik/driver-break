package com.elotmanik.driverbreak.core.model

import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint

/** The `location` map of a restaurant. */
data class RestaurantLocation(
    val geopoint: GeoPoint,
    val geohash: String,
)

/** A document of the `restaurants` collection. */
data class Restaurant(
    val id: String,
    val ownerUid: String,
    val name: String,
    val address: String,
    val location: RestaurantLocation,
    val parkingInfo: String,
    val offerText: String,
    val offerActive: Boolean,
    /** Written only by the admin. */
    val validated: Boolean,
    val createdAt: Timestamp?,
) {
    companion object {
        /** Returns null when the document does not match the expected structure. */
        fun fromFirestore(data: Map<String, Any?>): Restaurant? {
            val reader = FirestoreMapReader(data)
            val location = reader.requiredMap(RestaurantFields.LOCATION) ?: return null
            return Restaurant(
                id = reader.requiredString(RestaurantFields.ID) ?: return null,
                ownerUid = reader.requiredString(RestaurantFields.OWNER_UID) ?: return null,
                name = reader.requiredString(RestaurantFields.NAME) ?: return null,
                address = reader.requiredString(RestaurantFields.ADDRESS) ?: return null,
                location = RestaurantLocation(
                    geopoint = location.requiredGeoPoint(RestaurantFields.LOCATION_GEOPOINT) ?: return null,
                    geohash = location.requiredString(RestaurantFields.LOCATION_GEOHASH) ?: return null,
                ),
                parkingInfo = reader.requiredString(RestaurantFields.PARKING_INFO) ?: return null,
                offerText = reader.requiredString(RestaurantFields.OFFER_TEXT) ?: return null,
                offerActive = reader.requiredBoolean(RestaurantFields.OFFER_ACTIVE) ?: return null,
                validated = reader.requiredBoolean(RestaurantFields.VALIDATED) ?: return null,
                createdAt = reader.optionalTimestamp(RestaurantFields.CREATED_AT),
            )
        }
    }
}
