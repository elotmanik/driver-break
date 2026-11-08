package com.elotmanik.driverbreak.driver.bubble

/** Top-left of the bubble group, in pixels, from the top-left of the safe area's parent. */
data class BubblePoint(val x: Int, val y: Int)

/**
 * Keeps the whole bubble group on screen. The ✓ button, the icon and the ✗
 * button stay in that order; the group moves instead of dropping a button.
 */
object BubbleLayout {
    fun clamp(
        desiredX: Int,
        desiredY: Int,
        groupWidth: Int,
        groupHeight: Int,
        minX: Int,
        minY: Int,
        maxXExclusive: Int,
        maxYExclusive: Int,
    ): BubblePoint {
        val maxX = (maxXExclusive - groupWidth).coerceAtLeast(minX)
        val maxY = (maxYExclusive - groupHeight).coerceAtLeast(minY)
        return BubblePoint(
            x = desiredX.coerceIn(minX, maxX),
            y = desiredY.coerceIn(minY, maxY),
        )
    }
}
