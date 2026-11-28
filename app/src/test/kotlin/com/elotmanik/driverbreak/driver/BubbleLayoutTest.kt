package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.driver.bubble.BubbleArea
import com.elotmanik.driverbreak.driver.bubble.BubbleLayout
import com.elotmanik.driverbreak.driver.bubble.BubbleSide
import com.elotmanik.driverbreak.driver.bubble.CarMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleLayoutTest {

    // A 1000 by 2000 display with a 60 px status bar and a 100 px navigation bar.
    private val area = BubbleArea(left = 0, top = 60, right = 1000, bottom = 1900, displayWidth = 1000)

    @Test
    fun anchoredToTheRightTheIconIsPartlyOutOfTheScreen() {
        val x = BubbleLayout.anchoredIconX(BubbleSide.Right, ICON, OVERHANG, area)

        assertEquals(1000 + OVERHANG, x + ICON)
    }

    @Test
    fun anchoredToTheLeftTheIconIsPartlyOutOfTheScreen() {
        assertEquals(-OVERHANG, BubbleLayout.anchoredIconX(BubbleSide.Left, ICON, OVERHANG, area))
    }

    @Test
    fun theVisiblePartOfTheIconIsAsWideAsAButtonSoTheButtonsNeedNoExtraRoom() {
        assertEquals(BUTTON, ICON - BubbleLayout.overhang(ICON, BUTTON))
        assertEquals(0, BubbleLayout.overhang(iconSize = 40, buttonSize = 48))
    }

    @Test
    fun theIconStopsAgainstABarOrACutoutOnTheSide() {
        val landscape = BubbleArea(left = 80, top = 60, right = 1900, bottom = 1000, displayWidth = 2000)

        assertEquals(80, BubbleLayout.anchoredIconX(BubbleSide.Left, ICON, OVERHANG, landscape))
        assertEquals(1900, BubbleLayout.anchoredIconX(BubbleSide.Right, ICON, OVERHANG, landscape) + ICON)
    }

    @Test
    fun aReleasedBubbleGoesToTheNearestEdge() {
        assertEquals(BubbleSide.Left, BubbleLayout.nearestSide(iconX = 499 - ICON / 2, iconSize = ICON, area = area))
        assertEquals(BubbleSide.Right, BubbleLayout.nearestSide(iconX = 500 - ICON / 2, iconSize = ICON, area = area))
        assertEquals(BubbleSide.Left, BubbleLayout.nearestSide(iconX = -OVERHANG, iconSize = ICON, area = area))
        assertEquals(BubbleSide.Right, BubbleLayout.nearestSide(iconX = 950, iconSize = ICON, area = area))
    }

    @Test
    fun aDraggedIconFollowsTheFingerBetweenTheTwoEdges() {
        assertEquals(300, BubbleLayout.draggedIconX(300, ICON, OVERHANG, area))
        assertEquals(-OVERHANG, BubbleLayout.draggedIconX(-400, ICON, OVERHANG, area))
        assertEquals(1000 + OVERHANG - ICON, BubbleLayout.draggedIconX(1400, ICON, OVERHANG, area))
    }

    @Test
    fun theIconKeepsTheHeightWhereItWasDropped() {
        assertEquals(700, BubbleLayout.groupY(desiredIconY = 700, iconTopInGroup = 0, groupHeight = ICON, area = area))
        assertEquals(648, BubbleLayout.groupY(desiredIconY = 700, iconTopInGroup = 52, groupHeight = 168, area = area))
    }

    @Test
    fun theGroupStaysBelowTheStatusBar() {
        assertEquals(60, BubbleLayout.groupY(desiredIconY = 70, iconTopInGroup = 52, groupHeight = 168, area = area))
    }

    @Test
    fun theGroupStaysAboveTheNavigationBar() {
        assertEquals(1732, BubbleLayout.groupY(desiredIconY = 1890, iconTopInGroup = 52, groupHeight = 168, area = area))
    }

    @Test
    fun aGroupTallerThanTheScreenIsPinnedToTheTopWithoutThrowing() {
        assertEquals(60, BubbleLayout.groupY(desiredIconY = 500, iconTopInGroup = 52, groupHeight = 3000, area = area))
    }

    @Test
    fun theDetailsNeverReachTheMiddleOfTheScreen() {
        assertEquals(400, BubbleLayout.detailsMaxWidth(preferred = 600, area = area))
        assertEquals(220, BubbleLayout.detailsMaxWidth(preferred = 220, area = area))
    }

    @Test
    fun theDetailsTakeOnlyTheHeightLeftByTheButtonsAndTheIcon() {
        assertEquals(200, BubbleLayout.detailsMaxHeight(preferred = 200, columnHeight = 172, area = area))
        assertEquals(1840 - 1700, BubbleLayout.detailsMaxHeight(preferred = 200, columnHeight = 1700, area = area))
        assertEquals(0, BubbleLayout.detailsMaxHeight(preferred = 200, columnHeight = 1900, area = area))
    }

    private companion object {
        const val ICON = 64
        const val BUTTON = 48
        const val OVERHANG = 16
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

    @Test
    fun aButtonKeepsItsMinimumUntilItsMarkNeedsMore() {
        assertEquals(126, BubbleLayout.fittedSize(minSize = 126, markWidth = 60, markHeight = 70, stroke = 5))
        // ×2.0 at 420 dpi: the mark's line no longer fits in 48dp inside a 2dp ring.
        assertEquals(145, BubbleLayout.fittedSize(minSize = 126, markWidth = 90, markHeight = 135, stroke = 5))
        assertEquals(110, BubbleLayout.fittedSize(minSize = 50, markWidth = 100, markHeight = 40, stroke = 5))
    }
}
