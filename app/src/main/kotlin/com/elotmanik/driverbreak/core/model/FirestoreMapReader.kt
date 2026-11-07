package com.elotmanik.driverbreak.core.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint

/**
 * Reads typed values from a Firestore document map.
 *
 * Required readers return null when the field is missing or has the wrong
 * type, so a model decoder can reject the whole document with `?: return null`.
 */
internal class FirestoreMapReader(private val data: Map<*, *>) {

    fun requiredString(field: String): String? = data[field] as? String

    fun requiredBoolean(field: String): Boolean? = data[field] as? Boolean

    fun requiredGeoPoint(field: String): GeoPoint? = data[field] as? GeoPoint

    fun requiredMap(field: String): FirestoreMapReader? =
        (data[field] as? Map<*, *>)?.let(::FirestoreMapReader)

    fun optionalString(field: String): String? = data[field] as? String

    fun optionalTimestamp(field: String): Timestamp? = data[field] as? Timestamp
}
