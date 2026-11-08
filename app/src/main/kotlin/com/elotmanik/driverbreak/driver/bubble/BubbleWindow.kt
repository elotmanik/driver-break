package com.elotmanik.driverbreak.driver.bubble

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.elotmanik.driverbreak.R
import kotlin.math.abs

/**
 * The overlay window: ✓ above the icon, ✗ below it. The icon is only a drag
 * handle. Near a screen edge the whole group shifts so neither button is cut off.
 */
class BubbleWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onAnswer: (accepted: Boolean) -> Unit,
) {
    private val buttonSize = dimen(R.dimen.bubble_button_size)
    private val iconSize = dimen(R.dimen.bubble_icon_size)
    private val gap = dimen(R.dimen.bubble_gap)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val accept = actionButton(
        id = R.id.bubble_accept,
        mark = context.getString(R.string.bubble_accept_mark),
        description = context.getString(R.string.bubble_accept),
        background = circle(ACCEPT_COLOR),
        accepted = true,
    )
    private val decline = actionButton(
        id = R.id.bubble_decline,
        mark = context.getString(R.string.bubble_decline_mark),
        description = context.getString(R.string.bubble_decline),
        background = square(DECLINE_COLOR),
        accepted = false,
    )
    private val icon = TextView(context).apply {
        id = R.id.bubble_icon
        text = context.getString(R.string.bubble_icon_mark)
        contentDescription = context.getString(R.string.bubble_icon)
        gravity = Gravity.CENTER
        setTextColor(ICON_MARK_COLOR)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        background = circle(ICON_COLOR)
        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
            topMargin = gap
            bottomMargin = gap
        }
        isClickable = false
        setOnTouchListener { _, event -> onIconTouch(event) }
    }
    private val details = TextView(context).apply {
        id = R.id.bubble_details
        setTextColor(DETAILS_TEXT_COLOR)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        background = square(DETAILS_BACKGROUND_COLOR)
        val padding = gap * 2
        setPadding(padding, padding, padding, padding)
        maxWidth = dimen(R.dimen.bubble_details_max_width)
        maxLines = DETAILS_MAX_LINES
        isVisible = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = gap }
    }
    private val group = LinearLayout(context).apply {
        id = R.id.bubble_group
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(accept)
        addView(icon)
        addView(decline)
        addView(details)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (added && !moving) moveGroup(desiredX, desiredY)
        }
    }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply {
        // Absolute left, so a drag in screen X moves the window the same way in RTL.
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        setTitle(context.getString(R.string.bubble_icon))
    }

    private var added = false
    private var moving = false
    private var desiredX = 0
    private var desiredY = 0
    private var placed = false
    private var dragging = false
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartX = 0
    private var dragStartY = 0

    fun render(model: BubbleModel) {
        ensureAdded()
        accept.isVisible = model.showButtons
        decline.isVisible = model.showButtons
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
        placed = false
        windowManager.removeView(group)
    }

    private fun ensureAdded() {
        if (added) return
        // Set before addView: the first layout runs inside addView and places the group.
        added = true
        try {
            windowManager.addView(group, params)
        } catch (error: RuntimeException) {
            added = false
            throw error
        }
    }

    private fun moveGroup(x: Int, y: Int) {
        if (!added || moving || group.width == 0 || group.height == 0) return
        moving = true
        try {
            moveGroupInside(x, y)
        } finally {
            moving = false
        }
    }

    private fun moveGroupInside(x: Int, y: Int) {
        val safe = safeArea()
        if (!placed) {
            desiredX = safe.right - group.width
            desiredY = safe.top + (safe.height() - group.height) / 2
            placed = true
        } else {
            desiredX = x
            desiredY = y
        }
        val clamped = BubbleLayout.clamp(
            desiredX = desiredX,
            desiredY = desiredY,
            groupWidth = group.width,
            groupHeight = group.height,
            minX = safe.left,
            minY = safe.top,
            maxXExclusive = safe.right,
            maxYExclusive = safe.bottom,
        )
        desiredX = clamped.x
        desiredY = clamped.y
        if (params.x == clamped.x && params.y == clamped.y) return
        params.x = clamped.x
        params.y = clamped.y
        windowManager.updateViewLayout(group, params)
    }

    /**
     * The icon consumes the whole gesture. A tap does nothing, and a drag moves
     * the group. The buttons never see that gesture, so a drag cannot press them.
     */
    private fun onIconTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartX = params.x
                dragStartY = params.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val dx = event.rawX - dragStartRawX
                val dy = event.rawY - dragStartRawY
                if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) dragging = true
                if (dragging) moveGroup(dragStartX + dx.toInt(), dragStartY + dy.toInt())
            }
        }
        return true
    }

    private fun actionButton(
        id: Int,
        mark: String,
        description: String,
        background: GradientDrawable,
        accepted: Boolean,
    ) = TextView(context).apply {
        this.id = id
        text = mark
        contentDescription = description
        gravity = Gravity.CENTER
        setTextColor(BUTTON_MARK_COLOR)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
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

    private fun safeArea(): android.graphics.Rect {
        val size = android.graphics.Point()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            size.x = bounds.width()
            size.y = bounds.height()
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(size)
        }
        // System bars cover the group, and an overlay's window insets are often
        // zero, so the bar sizes come from the framework dimens on every API.
        val top = systemBar("status_bar_height")
        val bottom = systemBar("navigation_bar_height")
        return android.graphics.Rect(0, top, size.x, (size.y - bottom).coerceAtLeast(top))
    }

    private fun dimen(id: Int) = context.resources.getDimensionPixelSize(id)

    private fun systemBar(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun square(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 0f
        setColor(color)
    }

    private companion object {
        const val ACCEPT_COLOR = 0xFF1B8A3A.toInt()
        const val DECLINE_COLOR = 0xFFC62828.toInt()
        const val ICON_COLOR = 0xFF16324F.toInt()
        const val ICON_MARK_COLOR = 0xFFFFFFFF.toInt()
        const val BUTTON_MARK_COLOR = 0xFFFFFFFF.toInt()
        const val DETAILS_TEXT_COLOR = 0xFFFFFFFF.toInt()
        const val DETAILS_BACKGROUND_COLOR = 0xF0161820.toInt()
        const val DETAILS_MAX_LINES = 6
    }
}
