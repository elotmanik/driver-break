package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.messageRes
import com.elotmanik.driverbreak.merchant.dashboard.MerchantOfferLimits
import com.elotmanik.driverbreak.merchant.dashboard.MerchantRestaurantsState
import com.elotmanik.driverbreak.merchant.dashboard.normalizeOfferText
import com.elotmanik.driverbreak.merchant.dashboard.offerTextDraft
import com.elotmanik.driverbreak.merchant.dashboard.restaurantsStateOf
import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MerchantDashboardStateTest {

    private val createdAt = Timestamp(1_700_000_000, 0)

    private val restaurantDocument: Map<String, Any?> = mapOf(
        "id" to "r1",
        "ownerUid" to "m1",
        "name" to "Chez Marco",
        "address" to "1 rue de la Paix",
        "location" to mapOf("geopoint" to GeoPoint(48.8686, 2.3314), "geohash" to "u09tvw0f"),
        "parkingInfo" to "stationnement souvent disponible",
        "offerText" to "café offert",
        "offerActive" to true,
        "validated" to true,
        "createdAt" to createdAt,
    )

    @Test
    fun emptyCacheStaysLoading() {
        assertEquals(
            MerchantRestaurantsState.Loading,
            restaurantsStateOf(emptyList(), fromCache = true),
        )
    }

    @Test
    fun emptyServerMeansNoRestaurant() {
        assertEquals(
            MerchantRestaurantsState.Empty,
            restaurantsStateOf(emptyList(), fromCache = false),
        )
    }

    @Test
    fun readableDocumentLoads() {
        val state = restaurantsStateOf(listOf(restaurantDocument), fromCache = false)

        val loaded = state as MerchantRestaurantsState.Loaded
        assertEquals("Chez Marco", loaded.restaurants.single().name)
        assertEquals("café offert", loaded.restaurants.single().offerText)
    }

    @Test
    fun unreadableDocumentFails() {
        val state = restaurantsStateOf(listOf(mapOf("id" to "x")), fromCache = false)

        assertEquals(MerchantRestaurantsState.Failed(AppError.UNKNOWN), state)
    }

    @Test
    fun offerLineIsTrimmed() {
        val text = normalizeOfferText("  café offert  ")

        assertEquals(Outcome.Success("café offert"), text)
    }

    @Test
    fun blankOfferLineIsAllowed() {
        assertEquals(Outcome.Success(""), normalizeOfferText("   "))
    }

    @Test
    fun offerLineOverTheRuleLimitIsRejected() {
        val text = normalizeOfferText("a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH + 1))

        assertEquals(Outcome.Failure(AppError.OFFER_TEXT_TOO_LONG), text)
        assertEquals(R.string.error_offer_too_long, AppError.OFFER_TEXT_TOO_LONG.messageRes())
    }

    @Test
    fun offerLineAtTheRuleLimitIsKept() {
        val line = "a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH)
        val text = normalizeOfferText(line)

        assertTrue(text is Outcome.Success)
        assertEquals(line, (text as Outcome.Success).value)
    }

    @Test
    fun offerLineDoesNotSplitAnEmoji() {
        val emoji = "\uD83C\uDF54"
        val withinLimit = "a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH - emoji.length) + emoji
        val pastLimit = "a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH - 1) + emoji

        assertEquals(withinLimit, offerTextDraft(withinLimit))
        assertEquals("a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH - 1), offerTextDraft(pastLimit))
        assertFalse(Character.isHighSurrogate(offerTextDraft(pastLimit).last()))
    }

    @Test
    fun pastedLineBreaksBecomeSpaces() {
        assertEquals("sandwich offert", offerTextDraft("sandwich\noffert"))
        assertEquals("sandwich offert", offerTextDraft("sandwich\r\noffert"))
        assertEquals(Outcome.Success("sandwich offert"), normalizeOfferText("  sandwich\noffert  "))
    }
}
