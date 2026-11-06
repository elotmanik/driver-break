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
            return Visit(
                id = data[VisitFields.ID] as? String ?: return null,
                driverUid = data[VisitFields.DRIVER_UID] as? String ?: return null,
                restaurantId = data[VisitFields.RESTAURANT_ID] as? String ?: return null,
                scannedAt = data[VisitFields.SCANNED_AT] as? Timestamp,
                scannedByUid = data[VisitFields.SCANNED_BY_UID] as? String ?: return null,
            )
        }
    }
}
