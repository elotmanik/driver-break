package com.elotmanik.driverbreak.driver.bubble

/** The screen edge the bubble sticks to. */
enum class BubbleSide { Left, Right }

/** The part of the display that no system bar or cutout covers, in pixels. */
data class BubbleArea(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val displayWidth: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Where the bubble goes. The icon sticks out of the left or right edge of the
 * screen. The buttons and the offer details line up on the visible part of that
 * edge, so the group never has to move back inside to show them.
 */
object BubbleLayout {
    private const val DETAILS_WIDTH_NUMERATOR = 2
    private const val DETAILS_WIDTH_DENOMINATOR = 5

    /**
     * The side of a round or square button holding one line of text: at least [minSize], and
     * enough for the line's [markWidth] and [markHeight] inside a [stroke] on each side. The
     * marks are in sp, so the buttons grow with the driver's font size (#82).
     */
    fun fittedSize(minSize: Int, markWidth: Int, markHeight: Int, stroke: Int): Int =
        maxOf(minSize, maxOf(markWidth, markHeight) + 2 * stroke)

    /** How much of the icon is out of the screen. The visible part is as wide as a button. */
    fun overhang(iconSize: Int, buttonSize: Int): Int = (iconSize - buttonSize).coerceAtLeast(0)

    /**
     * A bar or a cutout on that side is not a screen edge the icon may slide under,
     * so the icon stops against it.
     */
    fun overhangOn(side: BubbleSide, overhang: Int, area: BubbleArea): Int {
        val atScreenEdge = when (side) {
            BubbleSide.Left -> area.left == 0
            BubbleSide.Right -> area.right == area.displayWidth
        }
        return if (atScreenEdge) overhang else 0
    }

    /** The edge closest to the icon's center. */
    fun nearestSide(iconX: Int, iconSize: Int, area: BubbleArea): BubbleSide {
        val fromLeft = iconX + iconSize / 2 - area.left
        return if (fromLeft < area.width / 2) BubbleSide.Left else BubbleSide.Right
    }

    /** The icon's left once the bubble is anchored to [side]. */
    fun anchoredIconX(side: BubbleSide, iconSize: Int, overhang: Int, area: BubbleArea): Int {
        val hidden = overhangOn(side, overhang, area)
        return when (side) {
            BubbleSide.Left -> area.left - hidden
            BubbleSide.Right -> area.right + hidden - iconSize
        }
    }

    /** The icon's left while it follows the finger: anywhere between its two anchors. */
    fun draggedIconX(desiredX: Int, iconSize: Int, overhang: Int, area: BubbleArea): Int {
        val min = anchoredIconX(BubbleSide.Left, iconSize, overhang, area)
        val max = anchoredIconX(BubbleSide.Right, iconSize, overhang, area).coerceAtLeast(min)
        return desiredX.coerceIn(min, max)
    }

    /**
     * The group's top. The icon is [iconTopInGroup] below it and wants to be at
     * [desiredIconY]. The whole height stays clear of the status and navigation bars.
     */
    fun groupY(desiredIconY: Int, iconTopInGroup: Int, groupHeight: Int, area: BubbleArea): Int {
        val maxY = (area.bottom - groupHeight).coerceAtLeast(area.top)
        return (desiredIconY - iconTopInGroup).coerceIn(area.top, maxY)
    }

    /** The details stay on the bubble's side and never reach the middle of the screen. */
    fun detailsMaxWidth(preferred: Int, area: BubbleArea): Int =
        minOf(preferred, area.width * DETAILS_WIDTH_NUMERATOR / DETAILS_WIDTH_DENOMINATOR)

    /** The room left for the details below the buttons and the icon. */
    fun detailsMaxHeight(preferred: Int, columnHeight: Int, area: BubbleArea): Int =
        minOf(preferred, area.height - columnHeight).coerceAtLeast(0)
}
