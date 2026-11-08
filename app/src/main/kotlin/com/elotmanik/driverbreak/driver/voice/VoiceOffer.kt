package com.elotmanik.driverbreak.driver.voice

/**
 * The partner offer the voice layer announces.
 *
 * Built from the partner search result (#5). It holds only what is said
 * aloud and shown: never the driver's position.
 */
data class VoiceOffer(
    val restaurantId: String,
    val name: String,
    val distanceMeters: Int,
    val parkingInfo: String,
    val offerText: String,
)

/** The driver's answer to an offer. */
enum class OfferAnswer { ACCEPT, DECLINE }

/** How the driver answered, so the first answer can win whatever its source. */
enum class AnswerSource { VOICE, BUTTON }
