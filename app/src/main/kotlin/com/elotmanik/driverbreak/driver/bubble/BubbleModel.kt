package com.elotmanik.driverbreak.driver.bubble

import com.elotmanik.driverbreak.driver.search.PartnerMatch

/** What the bubble shows. It never carries the driver's position or speed. */
data class BubbleModel(
    val active: Boolean,
    val partner: BubblePartner? = null,
    val carStopped: Boolean = false,
    val answer: OfferAnswer? = null,
    val driverHomeVisible: Boolean = false,
) {
    /** ✓ and ✗ stay up only while an offer is waiting for an answer. */
    val showButtons: Boolean
        get() = active && partner != null && answer == null

    /**
     * Offer text is a driving distraction, so it is shown only when the car is
     * stopped. A declined offer stays hidden. So does an offer the driver home
     * already shows: the details would repeat it and cover that screen (#76).
     */
    val showDetails: Boolean
        get() = active && partner != null && carStopped && answer != OfferAnswer.Declined && !driverHomeVisible

    companion object {
        fun inactive() = BubbleModel(active = false)
    }
}

/** The offer on the bubble. The driver's coordinates are not part of it. */
data class BubblePartner(
    val id: String,
    val name: String,
    val offerText: String,
    val parkingInfo: String,
    val distanceMeters: Int,
)

enum class OfferAnswer {
    Accepted,
    Declined,
}

fun PartnerMatch.toBubblePartner() = BubblePartner(
    id = id,
    name = name,
    offerText = offerText,
    parkingInfo = parkingInfo,
    distanceMeters = distanceMeters,
)
