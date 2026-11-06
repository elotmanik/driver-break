package com.elotmanik.driverbreak.core.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirestoreMappingTest {

    @Test
    fun userRoleParsesKnownValues() {
        assertEquals(UserRole.DRIVER, UserRole.fromFirestoreValue("driver"))
        assertEquals(UserRole.MERCHANT, UserRole.fromFirestoreValue("merchant"))
        assertEquals(UserRole.ADMIN, UserRole.fromFirestoreValue("admin"))
        assertNull(UserRole.fromFirestoreValue("superuser"))
        assertNull(UserRole.fromFirestoreValue(null))
    }

    @Test
    fun adminIsNotSelectableInTheApp() {
        assertEquals(listOf(UserRole.DRIVER, UserRole.MERCHANT), UserRole.selectable)
    }

    @Test
    fun userProfileMapsDriverDocument() {
        val createdAt = Timestamp(1_700_000_000, 0)
        val profile = UserProfile.fromFirestore(
            mapOf(
                "uid" to "u1",
                "role" to "driver",
                "name" to "Karim",
                "email" to "karim@example.com",
                "qrToken" to "token",
                "createdAt" to createdAt,
            ),
        )
        assertEquals(UserProfile("u1", UserRole.DRIVER, "Karim", "karim@example.com", "token", createdAt), profile)
    }

    @Test
    fun userProfileRejectsUnknownRole() {
        assertNull(UserProfile.fromFirestore(mapOf("uid" to "u1", "role" to "superuser")))
    }

    @Test
    fun restaurantMapsLocation() {
        val restaurant = Restaurant.fromFirestore(
            mapOf(
                "id" to "r1",
                "ownerUid" to "m1",
                "name" to "Chez Marco",
                "address" to "1 rue de la Paix",
                "location" to mapOf("geopoint" to GeoPoint(48.8686, 2.3314), "geohash" to "u09tvw0f"),
                "parkingInfo" to "stationnement souvent disponible",
                "offerText" to "café offert",
                "offerActive" to true,
                "validated" to false,
            ),
        )
        assertEquals("u09tvw0f", restaurant?.location?.geohash)
        assertEquals(48.8686, restaurant?.location?.geopoint?.latitude ?: 0.0, 0.0)
        assertEquals(false, restaurant?.validated)
    }

    @Test
    fun restaurantWithoutLocationIsRejected() {
        assertNull(Restaurant.fromFirestore(mapOf("id" to "r1", "ownerUid" to "m1")))
    }

    @Test
    fun visitMapsDocument() {
        val visit = Visit.fromFirestore(
            mapOf("id" to "v1", "driverUid" to "d1", "restaurantId" to "r1", "scannedByUid" to "m1"),
        )
        assertEquals(Visit("v1", "d1", "r1", null, "m1"), visit)
    }
}
