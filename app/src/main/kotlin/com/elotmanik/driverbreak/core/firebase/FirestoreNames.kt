package com.elotmanik.driverbreak.core.firebase

/**
 * Firestore collection and field names, as defined in ARCHITECTURE.md.
 *
 * Use these constants instead of string literals. Keep them in sync with
 * firestore.rules and functions/src/firestoreNames.ts.
 */
object FirestoreCollections {
    const val USERS = "users"
    const val RESTAURANTS = "restaurants"
    const val VISITS = "visits"
}

object UserFields {
    const val UID = "uid"
    const val ROLE = "role"
    const val NAME = "name"
    const val EMAIL = "email"
    const val QR_TOKEN = "qrToken"
    const val QR_TOKEN_ISSUED_AT = "qrTokenIssuedAt"
    const val CREATED_AT = "createdAt"
}

object RestaurantFields {
    const val ID = "id"
    const val OWNER_UID = "ownerUid"
    const val NAME = "name"
    const val ADDRESS = "address"
    const val LOCATION = "location"
    const val PARKING_INFO = "parkingInfo"
    const val OFFER_TEXT = "offerText"
    const val OFFER_ACTIVE = "offerActive"
    const val VALIDATED = "validated"
    const val CREATED_AT = "createdAt"

    /** Keys inside the [LOCATION] map. */
    const val LOCATION_GEOPOINT = "geopoint"
    const val LOCATION_GEOHASH = "geohash"

    /** Field path for geohash range queries. */
    const val LOCATION_GEOHASH_PATH = "$LOCATION.$LOCATION_GEOHASH"
}

object VisitFields {
    const val ID = "id"
    const val DRIVER_UID = "driverUid"
    const val RESTAURANT_ID = "restaurantId"
    const val SCANNED_AT = "scannedAt"
    const val SCANNED_BY_UID = "scannedByUid"
}
