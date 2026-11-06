package com.elotmanik.driverbreak.core.model

/** A user's role, stored in the `role` field of `users`. */
enum class UserRole(val firestoreValue: String) {
    DRIVER("driver"),
    MERCHANT("merchant"),

    /** Assigned manually, never from the app. */
    ADMIN("admin"),
    ;

    companion object {
        /** Roles a user can pick in the app when creating their profile. */
        val selectable: List<UserRole> = listOf(DRIVER, MERCHANT)

        fun fromFirestoreValue(value: String?): UserRole? =
            entries.firstOrNull { it.firestoreValue == value }
    }
}
