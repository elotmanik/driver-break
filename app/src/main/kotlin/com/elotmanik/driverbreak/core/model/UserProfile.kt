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
            val uid = data[UserFields.UID] as? String ?: return null
            val role = UserRole.fromFirestoreValue(data[UserFields.ROLE] as? String) ?: return null
            return UserProfile(
                uid = uid,
                role = role,
                name = data[UserFields.NAME] as? String ?: "",
                email = data[UserFields.EMAIL] as? String ?: "",
                qrToken = data[UserFields.QR_TOKEN] as? String,
                createdAt = data[UserFields.CREATED_AT] as? Timestamp,
            )
        }
    }
}
