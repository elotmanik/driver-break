package com.elotmanik.driverbreak.driver.bubble

/**
 * Accept or decline the offer currently on the bubble.
 * Voice (#6) can call the same method the ✓ and ✗ buttons call.
 */
fun interface OfferAnswerListener {
    fun onOfferAnswer(accepted: Boolean)
}
