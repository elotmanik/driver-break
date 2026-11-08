package com.elotmanik.driverbreak.driver.search

/**
 * The partner the search shows. [latitude] and [longitude] are the restaurant's,
 * for the hand-off to navigation. The driver's own position is not part of it.
 */
data class PartnerMatch(
    val id: String,
    val name: String,
    val distanceMeters: Int,
    val offerText: String,
    val parkingInfo: String,
    val latitude: Double,
    val longitude: Double,
)
