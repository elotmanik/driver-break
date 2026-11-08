package com.elotmanik.driverbreak.driver.bubble

/** Whether the car counts as stopped, from a speed that is not kept afterwards. */
object CarMotion {
    /**
     * Below a walking pace. A missing speed does not count as stopped: details
     * stay hidden until the device reports that the car is still.
     */
    const val STOPPED_BELOW_METERS_PER_SECOND = 1f

    fun isStopped(speedMetersPerSecond: Float?): Boolean =
        speedMetersPerSecond != null &&
            speedMetersPerSecond >= 0f &&
            speedMetersPerSecond < STOPPED_BELOW_METERS_PER_SECOND
}
