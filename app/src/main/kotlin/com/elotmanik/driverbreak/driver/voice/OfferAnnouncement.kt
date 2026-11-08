package com.elotmanik.driverbreak.driver.voice

import android.content.res.Resources
import com.elotmanik.driverbreak.R
import kotlin.math.roundToInt

/**
 * Builds the short French announcement, for example "Chez Marco, à 200 mètres,
 * stationnement souvent disponible, sandwich et boisson à 7 euros. Voulez-vous
 * y aller ?". Blank parts are left out rather than invented.
 */
fun Resources.offerAnnouncement(offer: VoiceOffer): String {
    val parking = when (val line = parkingLine(offer.parkingInfo)) {
        is ParkingLine.Merchant -> line.text
        ParkingLine.HonestDefault -> getString(R.string.voice_parking_honest_default)
        ParkingLine.None -> null
    }
    val parts = listOfNotNull(
        offer.name.cleanPart(),
        spokenDistanceMeters(offer.distanceMeters).let { meters ->
            getQuantityString(R.plurals.voice_announcement_distance, meters, meters)
        },
        parking,
        offer.offerText.cleanPart(),
    )
    return getString(R.string.voice_announcement, parts.joinToString(", "))
}

/** Rounded to 50 meters: the driver needs an idea of the distance, not a measurement. */
fun spokenDistanceMeters(distanceMeters: Int): Int =
    maxOf(DISTANCE_STEP_METERS, (distanceMeters / DISTANCE_STEP_METERS.toDouble()).roundToInt() * DISTANCE_STEP_METERS)

/** What the announcement says about parking. */
sealed interface ParkingLine {
    /** The merchant's own wording. */
    data class Merchant(val text: String) : ParkingLine

    /** The merchant's line promised a spot, which a restaurant cannot control. */
    data object HonestDefault : ParkingLine

    /** No parking line: nothing is said about parking. */
    data object None : ParkingLine
}

/**
 * The merchant's parking line, unless it promises what the street cannot keep,
 * such as "place garantie" or "toujours de la place".
 */
fun parkingLine(parkingInfo: String): ParkingLine {
    val cleaned = parkingInfo.cleanPart() ?: return ParkingLine.None
    val words = tokens(cleaned)
    val promises = words.any { it in OVERPROMISING_WORDS }
    return if (promises) ParkingLine.HonestDefault else ParkingLine.Merchant(cleaned)
}

private const val DISTANCE_STEP_METERS = 50

/**
 * Whole words, compared after [normalize], that promise a spot. Whole words, so
 * "rassuré" or "assurance" are not taken for a promise.
 */
private val OVERPROMISING_WORDS = setOf(
    "garanti", "garantie", "garantis", "garanties",
    "assure", "assuree", "assures", "assurees",
    "toujours",
    "promis", "promise", "promises",
)

/** Trimmed, without the final punctuation the sentence adds itself. */
private fun String.cleanPart(): String? = trim().trimEnd('.', '!', '?', ',', ';', ':').trim().ifEmpty { null }
