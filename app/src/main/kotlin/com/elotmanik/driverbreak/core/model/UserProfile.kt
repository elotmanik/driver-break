package com.elotmanik.driverbreak.core.model

import com.elotmanik.driverbreak.core.firebase.UserFields
import com.google.firebase.Timestamp

/** A document of the `users` collection. */
data class UserProfile(
    val uid: String,
    val role: UserRole,
    val name: String,
    val email: String,
    /** Set only for drivers, and written only by Cloud Functions. */
    val qrToken: String?,
    val createdAt: Timestamp?,
) {
    companion object {
        /** Returns null when the document does not match the expected structure. */
        fun fromFirestore(data: Map<String, Any?>): UserProfile? {
            val reader = FirestoreMapReader(data)
            return UserProfile(
                uid = reader.requiredString(UserFields.UID) ?: return null,
                role = UserRole.fromFirestoreValue(reader.requiredString(UserFields.ROLE)) ?: return null,
                name = reader.requiredString(UserFields.NAME) ?: return null,
                email = reader.requiredString(UserFields.EMAIL) ?: return null,
                qrToken = reader.optionalString(UserFields.QR_TOKEN),
                createdAt = reader.optionalTimestamp(UserFields.CREATED_AT),
            )
        }
    }
}
