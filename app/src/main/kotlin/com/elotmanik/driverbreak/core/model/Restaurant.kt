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
            val id = data[RestaurantFields.ID] as? String ?: return null
            val ownerUid = data[RestaurantFields.OWNER_UID] as? String ?: return null
            val locationData = data[RestaurantFields.LOCATION] as? Map<*, *> ?: return null
            val geopoint = locationData[RestaurantFields.LOCATION_GEOPOINT] as? GeoPoint ?: return null
            val geohash = locationData[RestaurantFields.LOCATION_GEOHASH] as? String ?: return null
            return Restaurant(
                id = id,
                ownerUid = ownerUid,
                name = data[RestaurantFields.NAME] as? String ?: "",
                address = data[RestaurantFields.ADDRESS] as? String ?: "",
                location = RestaurantLocation(geopoint = geopoint, geohash = geohash),
                parkingInfo = data[RestaurantFields.PARKING_INFO] as? String ?: "",
                offerText = data[RestaurantFields.OFFER_TEXT] as? String ?: "",
                offerActive = data[RestaurantFields.OFFER_ACTIVE] as? Boolean ?: false,
                validated = data[RestaurantFields.VALIDATED] as? Boolean ?: false,
                createdAt = data[RestaurantFields.CREATED_AT] as? Timestamp,
            )
        }
    }
}
