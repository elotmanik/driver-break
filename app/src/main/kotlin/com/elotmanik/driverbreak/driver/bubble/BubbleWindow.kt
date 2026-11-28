package com.elotmanik.driverbreak.driver.bubble

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.elotmanik.driverbreak.R
import kotlin.math.abs

/**
 * The overlay window: ✓ above the icon, ✗ below it. The icon is only a drag
 * handle. At rest it sticks to the left or right edge, partly out of the screen, and
 * the buttons and details line up on that edge. The group never goes under the
 * status or navigation bar. See [BubbleLayout].
 */
class BubbleWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onAnswer: (accepted: Boolean) -> Unit,
) {
    private val buttonSize = maxOf(
        fittedSize(R.dimen.bubble_button_size, R.string.bubble_accept_mark, R.dimen.action_accept_ring_width),
        fittedSize(R.dimen.bubble_button_size, R.string.bubble_decline_mark, R.dimen.action_decline_border_width),
    )
    private val iconSize = fittedSize(R.dimen.bubble_icon_size, R.string.bubble_icon_mark, R.dimen.overlay_disc_ring_width)
    private val shadow = dimen(R.dimen.overlay_disc_shadow)
    private val gap = dimen(R.dimen.bubble_gap)
    private val overhang = BubbleLayout.overhang(iconSize, buttonSize)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val accept = actionButton(
        id = R.id.bubble_accept,
        mark = context.getString(R.string.bubble_accept_mark),
        description = context.getString(R.string.bubble_accept),
        markColor = color(R.color.action_on_accept),
        background = circle(
            color(R.color.action_accept),
            color(R.color.action_accept_ring),
            dimen(R.dimen.action_accept_ring_width),
        ),
        accepted = true,
    )
    private val decline = actionButton(
        id = R.id.bubble_decline,
        mark = context.getString(R.string.bubble_decline_mark),
        description = context.getString(R.string.bubble_decline),
        markColor = color(R.color.action_on_decline),
        background = square(
            color(R.color.action_decline),
            color(R.color.action_decline_border),
            dimen(R.dimen.action_decline_border_width),
        ),
        accepted = false,
    )
    private val icon = TextView(context).apply {
        id = R.id.bubble_icon
        text = context.getString(R.string.bubble_icon_mark)
        contentDescription = context.getString(R.string.bubble_icon)
        gravity = Gravity.CENTER
        setTextColor(color(R.color.overlay_on_disc))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, MARK_TEXT_SP)
        background = circle(
            color(R.color.overlay_disc),
            color(R.color.overlay_disc_ring),
            dimen(R.dimen.overlay_disc_ring_width),
        )
        elevation = dimen(R.dimen.overlay_disc_shadow).toFloat()
        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
            topMargin = gap
            bottomMargin = gap
        }
        isClickable = false
        setOnTouchListener { _, event -> onIconTouch(event) }
    }
    private val details = TextView(context).apply {
        id = R.id.bubble_details
        setTextColor(color(R.color.overlay_on_details))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        background = square(color(R.color.overlay_details_background))
        val padding = gap * 2
        setPadding(padding, padding, padding, padding)
        isVisible = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = gap }
    }
    private val group = LinearLayout(context).apply {
        id = R.id.bubble_group
        orientation = LinearLayout.VERTICAL
        addView(accept)
        addView(icon)
        addView(decline)
        addView(details)
        // Room on both sides for the disc's shadow, which the window would cut otherwise. The
        // group is placed from the icon's own position, so the padding does not move the icon.
        setPadding(shadow, 0, shadow, 0)
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> onGroupLaidOut() }
    }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            // Lets the icon stick out of the screen, and makes x and y display coordinates.
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        // Absolute left, so a drag in screen X moves the window the same way in RTL.
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        setTitle(context.getString(R.string.bubble_icon))
        // [safeArea] keeps the group clear of the bars and cutout. The window manager
        // must not also offset the window by them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private var added = false
    private var side = BubbleSide.Right

    /**
     * The icon's top where the driver left it, or null before the first placement.
     * The buttons and details appearing can push the group away from it for a while.
     */
    private var restingIconY: Int? = null
    private var dragging = false
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartIconX = 0
    private var dragStartIconY = 0

    fun render(model: BubbleModel) {
        ensureAdded()
        accept.isVisible = model.showButtons
        decline.isVisible = model.showButtons
        fitDetails(safeArea())
        val partner = model.partner
        if (partner != null && model.showDetails) {
            details.isVisible = true
            details.text = detailsText(partner)
        } else {
            details.isVisible = false
        }
    }

    fun hide() {
        if (!added) return
        added = false
        side = BubbleSide.Right
        restingIconY = null
        dragging = false
        windowManager.removeView(group)
    }

    /** The screen turned or changed size, so its edges are somewhere else. */
    fun onScreenChanged() {
        if (!added) return
        dragging = false
        fitDetails(safeArea())
        anchor()
    }

    private fun ensureAdded() {
        if (added) return
        alignToSide(safeArea())
        // Set before addView: the first layout runs inside addView and places the group.
        added = true
        try {
            windowManager.addView(group, params)
        } catch (error: RuntimeException) {
            added = false
            throw error
        }
    }

    private fun onGroupLaidOut() {
        if (!added || group.width == 0 || group.height == 0) return
        // The icon is against the edge, where a swipe would otherwise go back.
        ViewCompat.setSystemGestureExclusionRects(
            group,
            listOf(Rect(icon.left, icon.top, icon.right, icon.bottom)),
        )
        if (dragging) return
        anchor()
    }

    /** Sticks the group to [side], at the height where the driver left the icon. */
    private fun anchor() {
        if (!added || group.width == 0 || group.height == 0) return
        val area = safeArea()
        alignToSide(area)
        val iconY = restingIconY ?: (area.top + (area.height - iconSize) / 2).also { restingIconY = it }
        moveIconTo(BubbleLayout.anchoredIconX(side, iconSize, overhang, area), iconY, area)
    }

    private fun moveIconTo(iconX: Int, desiredIconY: Int, area: BubbleArea) {
        val x = iconX - icon.left
        val y = BubbleLayout.groupY(desiredIconY, icon.top, group.height, area)
        if (params.x == x && params.y == y) return
        params.x = x
        params.y = y
        windowManager.updateViewLayout(group, params)
    }

    /** Lines the group up on [side]. Only the icon uses the part that is out of the screen. */
    @Suppress("RtlHardcoded")
    private fun alignToSide(area: BubbleArea) {
        val edge = if (side == BubbleSide.Left) Gravity.LEFT else Gravity.RIGHT
        val hidden = BubbleLayout.overhangOn(side, overhang, area)
        alignChild(icon, edge, 0)
        listOf(accept, decline, details).forEach { alignChild(it, edge, hidden) }
    }

    @Suppress("RtlHardcoded")
    private fun alignChild(child: View, edge: Int, outerMargin: Int) {
        val layout = child.layoutParams as LinearLayout.LayoutParams
        val left = if (edge == Gravity.LEFT) outerMargin else 0
        val right = if (edge == Gravity.RIGHT) outerMargin else 0
        if (layout.gravity == edge && layout.leftMargin == left && layout.rightMargin == right) return
        layout.gravity = edge
        layout.leftMargin = left
        layout.rightMargin = right
        child.layoutParams = layout
    }

    private fun fitDetails(area: BubbleArea) {
        val preferredHeight = details.lineHeight * DETAILS_MAX_LINES + details.paddingTop + details.paddingBottom
        val columnHeight = buttonSize * 2 + iconSize + gap * 3
        details.maxWidth = BubbleLayout.detailsMaxWidth(dimen(R.dimen.bubble_details_max_width), area)
        details.maxHeight = BubbleLayout.detailsMaxHeight(preferredHeight, columnHeight, area)
    }

    /**
     * The icon consumes the whole gesture. A tap does nothing, and a drag moves
     * the group, which sticks to the nearest edge when the finger lifts. The
     * buttons never see that gesture, so a drag cannot press them.
     */
    private fun onIconTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartIconX = params.x + icon.left
                dragStartIconY = params.y + icon.top
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> followFinger(event)
            MotionEvent.ACTION_UP -> {
                followFinger(event)
                stickToNearestSide()
            }
            MotionEvent.ACTION_CANCEL -> stickToNearestSide()
        }
        return true
    }

    private fun followFinger(event: MotionEvent) {
        val dx = event.rawX - dragStartRawX
        val dy = event.rawY - dragStartRawY
        if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) dragging = true
        if (!dragging || !added) return
        val area = safeArea()
        val iconX = BubbleLayout.draggedIconX(dragStartIconX + dx.toInt(), iconSize, overhang, area)
        moveIconTo(iconX, dragStartIconY + dy.toInt(), area)
    }

    private fun stickToNearestSide() {
        if (!dragging) return
        dragging = false
        side = BubbleLayout.nearestSide(params.x + icon.left, iconSize, safeArea())
        restingIconY = params.y + icon.top
        anchor()
    }

    private fun actionButton(
        id: Int,
        mark: String,
        description: String,
        markColor: Int,
        background: GradientDrawable,
        accepted: Boolean,
    ) = TextView(context).apply {
        this.id = id
        text = mark
        contentDescription = description
        gravity = Gravity.CENTER
        setTextColor(markColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, MARK_TEXT_SP)
        this.background = background
        layoutParams = LinearLayout.LayoutParams(buttonSize, buttonSize)
        setOnClickListener { onAnswer(accepted) }
    }

    private fun detailsText(partner: BubblePartner): String = buildList {
        add(context.getString(R.string.driver_partner_name_distance, partner.name, partner.distanceMeters))
        if (partner.offerText.isNotBlank()) {
            add(context.getString(R.string.driver_partner_offer, partner.offerText))
        }
        if (partner.parkingInfo.isNotBlank()) {
            add(context.getString(R.string.driver_partner_parking, partner.parkingInfo))
        }
    }.joinToString("\n")

    private fun safeArea(): BubbleArea {
        // System bars cover the group, and an overlay's window insets are often
        // zero, so the bar sizes come from the framework dimens on every API.
        var left = 0
        var top = systemBar("status_bar_height")
        var right = 0
        var bottom = systemBar("navigation_bar_height")
        val size = android.graphics.Point()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            size.x = metrics.bounds.width()
            size.y = metrics.bounds.height()
            // The insets only add what the dimens do not know: a cutout, or bars on the sides.
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            left = insets.left
            top = maxOf(top, insets.top)
            right = insets.right
            bottom = maxOf(bottom, insets.bottom)
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(size)
        }
        return BubbleArea(
            left = left,
            top = top,
            right = (size.x - right).coerceAtLeast(left),
            bottom = (size.y - bottom).coerceAtLeast(top),
            displayWidth = size.x,
        )
    }

    private fun dimen(id: Int) = context.resources.getDimensionPixelSize(id)

    /**
     * The size in [minSize] that grows to hold [mark] at the driver's font size, inside [stroke].
     * Measured on a TextView like the bubble's own, so fallback fonts and font padding count.
     */
    private fun fittedSize(minSize: Int, mark: Int, stroke: Int): Int {
        val view = TextView(context).apply {
            text = context.getString(mark)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, MARK_TEXT_SP)
        }
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(unspecified, unspecified)
        return BubbleLayout.fittedSize(dimen(minSize), view.measuredWidth, view.measuredHeight, dimen(stroke))
    }

    /** Overlay and action colors are not overridden at night: the bubble ignores the app's theme. */
    private fun color(id: Int) = context.getColor(id)

    private fun systemBar(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun circle(fill: Int, stroke: Int, strokeWidth: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(strokeWidth, stroke)
    }

    private fun square(fill: Int, stroke: Int? = null, strokeWidth: Int = 0) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 0f
        setColor(fill)
        if (stroke != null) setStroke(strokeWidth, stroke)
    }

    private companion object {
        const val DETAILS_MAX_LINES = 10
        const val MARK_TEXT_SP = 22f
    }
}
