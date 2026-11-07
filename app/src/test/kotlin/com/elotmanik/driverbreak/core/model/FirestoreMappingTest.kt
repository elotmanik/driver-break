package com.elotmanik.driverbreak.core.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirestoreMappingTest {

    private val createdAt = Timestamp(1_700_000_000, 0)

    private val driverDocument: Map<String, Any?> = mapOf(
        "uid" to "u1",
        "role" to "driver",
        "name" to "Karim",
        "email" to "karim@example.com",
        "qrToken" to "token",
        "createdAt" to createdAt,
    )

    private val restaurantDocument: Map<String, Any?> = mapOf(
        "id" to "r1",
        "ownerUid" to "m1",
        "name" to "Chez Marco",
        "address" to "1 rue de la Paix",
        "location" to mapOf("geopoint" to GeoPoint(48.8686, 2.3314), "geohash" to "u09tvw0f"),
        "parkingInfo" to "stationnement souvent disponible",
        "offerText" to "café offert",
        "offerActive" to true,
        "validated" to false,
        "createdAt" to createdAt,
    )

    private val visitDocument: Map<String, Any?> = mapOf(
        "id" to "v1",
        "driverUid" to "d1",
        "restaurantId" to "r1",
        "scannedAt" to createdAt,
        "scannedByUid" to "m1",
    )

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
        assertEquals(
            UserProfile("u1", UserRole.DRIVER, "Karim", "karim@example.com", "token", createdAt),
            UserProfile.fromFirestore(driverDocument),
        )
    }

    @Test
    fun userProfileKeepsQrTokenAndCreatedAtOptional() {
        val profile = UserProfile.fromFirestore(driverDocument - "qrToken" - "createdAt")
        assertNull(profile?.qrToken)
        assertNull(profile?.createdAt)
        assertEquals("u1", profile?.uid)
    }

    @Test
    fun userProfileRejectsUnknownRole() {
        assertNull(UserProfile.fromFirestore(driverDocument + ("role" to "superuser")))
    }

    @Test
    fun userProfileRejectsMissingRequiredFields() {
        listOf("uid", "role", "name", "email").forEach { field ->
            assertNull("missing $field", UserProfile.fromFirestore(driverDocument - field))
        }
    }

    @Test
    fun restaurantMapsDocument() {
        val restaurant = Restaurant.fromFirestore(restaurantDocument)
        assertEquals("u09tvw0f", restaurant?.location?.geohash)
        assertEquals(48.8686, restaurant?.location?.geopoint?.latitude ?: 0.0, 0.0)
        assertEquals(false, restaurant?.validated)
        assertEquals(true, restaurant?.offerActive)
    }

    @Test
    fun restaurantRejectsMissingName() {
        assertNull(Restaurant.fromFirestore(restaurantDocument - "name"))
    }

    @Test
    fun restaurantRejectsMissingValidated() {
        assertNull(Restaurant.fromFirestore(restaurantDocument - "validated"))
    }

    @Test
    fun restaurantRejectsMissingRequiredFields() {
        listOf(
            "id", "ownerUid", "name", "address", "location",
            "parkingInfo", "offerText", "offerActive", "validated",
        ).forEach { field ->
            assertNull("missing $field", Restaurant.fromFirestore(restaurantDocument - field))
        }
    }

    @Test
    fun restaurantRejectsWrongTypes() {
        assertNull(Restaurant.fromFirestore(restaurantDocument + ("validated" to "yes")))
        assertNull(Restaurant.fromFirestore(restaurantDocument + ("offerActive" to 1)))
    }

    @Test
    fun restaurantRejectsIncompleteLocation() {
        val withoutGeohash = restaurantDocument + ("location" to mapOf("geopoint" to GeoPoint(48.8, 2.3)))
        assertNull(Restaurant.fromFirestore(withoutGeohash))
    }

    @Test
    fun restaurantKeepsCreatedAtOptional() {
        assertNull(Restaurant.fromFirestore(restaurantDocument - "createdAt")?.createdAt)
        assertEquals("r1", Restaurant.fromFirestore(restaurantDocument - "createdAt")?.id)
    }

    @Test
    fun visitMapsDocument() {
        assertEquals(Visit("v1", "d1", "r1", createdAt, "m1"), Visit.fromFirestore(visitDocument))
    }

    @Test
    fun visitRejectsMissingRequiredFields() {
        listOf("id", "driverUid", "restaurantId", "scannedByUid").forEach { field ->
            assertNull("missing $field", Visit.fromFirestore(visitDocument - field))
        }
    }
}
