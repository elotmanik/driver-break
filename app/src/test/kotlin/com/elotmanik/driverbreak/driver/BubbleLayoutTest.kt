package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.driver.bubble.BubbleLayout
import com.elotmanik.driverbreak.driver.bubble.BubblePoint
import com.elotmanik.driverbreak.driver.bubble.CarMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleLayoutTest {

    @Test
    fun aGroupAlreadyInsideTheScreenStaysWhereItWasDragged() {
        val placed = BubbleLayout.clamp(
            desiredX = 100,
            desiredY = 200,
            groupWidth = 80,
            groupHeight = 160,
            minX = 0,
            minY = 0,
            maxXExclusive = 1000,
            maxYExclusive = 2000,
        )

        assertEquals(BubblePoint(100, 200), placed)
    }

    @Test
    fun theWholeGroupMovesDownWhenTheTopWouldCutAButtonOff() {
        val placed = BubbleLayout.clamp(
            desiredX = 40,
            desiredY = -30,
            groupWidth = 80,
            groupHeight = 160,
            minX = 0,
            minY = 20,
            maxXExclusive = 1000,
            maxYExclusive = 2000,
        )

        assertEquals(BubblePoint(40, 20), placed)
    }

    @Test
    fun theWholeGroupMovesUpWhenTheBottomWouldCutAButtonOff() {
        val placed = BubbleLayout.clamp(
            desiredX = 40,
            desiredY = 1900,
            groupWidth = 80,
            groupHeight = 160,
            minX = 0,
            minY = 0,
            maxXExclusive = 1000,
            maxYExclusive = 2000,
        )

        assertEquals(BubblePoint(40, 1840), placed)
    }

    @Test
    fun theGroupStaysInsideTheHorizontalEdges() {
        val left = BubbleLayout.clamp(desiredX = -10, desiredY = 50, groupWidth = 80, groupHeight = 40, minX = 5, minY = 0, maxXExclusive = 400, maxYExclusive = 800)
        val right = BubbleLayout.clamp(desiredX = 390, desiredY = 50, groupWidth = 80, groupHeight = 40, minX = 5, minY = 0, maxXExclusive = 400, maxYExclusive = 800)

        assertEquals(5, left.x)
        assertEquals(320, right.x)
    }

    @Test
    fun aGroupTallerThanTheScreenIsPinnedToTheTopWithoutThrowing() {
        val placed = BubbleLayout.clamp(
            desiredX = 0,
            desiredY = 500,
            groupWidth = 80,
            groupHeight = 3000,
            minX = 0,
            minY = 10,
            maxXExclusive = 1000,
            maxYExclusive = 2000,
        )

        assertEquals(BubblePoint(0, 10), placed)
    }
}

class CarMotionTest {

    @Test
    fun aReportedStandstillCountsAsStopped() {
        assertTrue(CarMotion.isStopped(0f))
        assertTrue(CarMotion.isStopped(CarMotion.STOPPED_BELOW_METERS_PER_SECOND - 0.01f))
    }

    @Test
    fun movingOrAnUnknownSpeedDoesNotCountAsStopped() {
        assertFalse(CarMotion.isStopped(CarMotion.STOPPED_BELOW_METERS_PER_SECOND))
        assertFalse(CarMotion.isStopped(8f))
        assertFalse(CarMotion.isStopped(null))
        assertFalse(CarMotion.isStopped(-1f))
    }
}
