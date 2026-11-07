package com.elotmanik.driverbreak.driver.location

import kotlinx.coroutines.flow.Flow

/** What the location source reports while it is being collected. */
sealed interface LocationUpdate {
    /** A device position. Kept in memory only: never store, log or send it. */
    data class Position(val latitude: Double, val longitude: Double) : LocationUpdate

    /** The location services are off, or the device cannot provide a location. */
    data object Unavailable : LocationUpdate

    /** The precise location permission is not granted. */
    data object PermissionMissing : LocationUpdate
}

/** The driver's location, available only after the driver activates the search. */
interface LocationTracker {
    fun hasPermission(): Boolean

    /**
     * A cold flow: the device is asked for its location only while this is
     * collected, and the request ends when collection is cancelled.
     */
    fun updates(): Flow<LocationUpdate>
}
