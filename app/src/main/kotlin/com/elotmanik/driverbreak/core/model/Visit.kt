package com.elotmanik.driverbreak.core.model

import com.elotmanik.driverbreak.core.firebase.VisitFields
import com.google.firebase.Timestamp

/** A document of the `visits` collection, created only by the scan Cloud Function. */
data class Visit(
    val id: String,
    val driverUid: String,
    val restaurantId: String,
    val scannedAt: Timestamp?,
    val scannedByUid: String,
) {
    companion object {
        /** Returns null when the document does not match the expected structure. */
        fun fromFirestore(data: Map<String, Any?>): Visit? {
            val reader = FirestoreMapReader(data)
            return Visit(
                id = reader.requiredString(VisitFields.ID) ?: return null,
                driverUid = reader.requiredString(VisitFields.DRIVER_UID) ?: return null,
                restaurantId = reader.requiredString(VisitFields.RESTAURANT_ID) ?: return null,
                scannedAt = reader.optionalTimestamp(VisitFields.SCANNED_AT),
                scannedByUid = reader.requiredString(VisitFields.SCANNED_BY_UID) ?: return null,
            )
        }
    }
}
