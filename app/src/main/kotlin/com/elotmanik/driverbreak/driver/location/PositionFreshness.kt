package com.elotmanik.driverbreak.driver.location

import android.os.SystemClock

/**
 * How old a position may be before the search stops using it.
 *
 * The fused provider keeps the flow open when the signal is lost, so a lost
 * signal shows up only as positions that stop arriving.
 */
object PositionFreshness {
    /**
     * A position this old or older is not searched from. Three update intervals:
     * at 50 km/h the car has moved about 400 meters, the width of the search band.
     */
    const val MAX_POSITION_AGE_MILLIS = 30_000L

    /**
     * With no fresh position for this long, the search ends. Long enough for a
     * tunnel, short enough that a driver in an underground car park is told.
     */
    const val NO_FRESH_POSITION_TIMEOUT_MILLIS = 180_000L
}

/** The limits a search applies. Tests may shorten them; the app uses [PositionFreshness]. */
data class PositionLimits(
    val maxPositionAgeMillis: Long = PositionFreshness.MAX_POSITION_AGE_MILLIS,
    val noFreshPositionTimeoutMillis: Long = PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS,
)

/** Milliseconds since boot, the clock Android stamps location fixes with. */
fun interface ElapsedClock {
    fun elapsedMillis(): Long

    companion object {
        val SYSTEM = ElapsedClock { SystemClock.elapsedRealtime() }
    }
}
