package com.elotmanik.driverbreak.driver.search

/** The band from the product brief: a partner 200 to 500 meters away. */
internal object PartnerSearchLimits {
    const val MIN_SEARCH_RADIUS_METERS = 200.0
    const val MAX_SEARCH_RADIUS_METERS = 500.0

    /**
     * A fix closer than this does not start another query. A stationary GPS
     * would otherwise read Firestore on every tick.
     */
    const val SEARCH_REQUERY_MOVEMENT_METERS = 50.0
}
