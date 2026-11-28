package com.elotmanik.driverbreak.driver

import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.TypedValue
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubblePartner
import com.elotmanik.driverbreak.driver.bubble.BubbleWindow
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.SystemDialogs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The bubble's ✓, ✗ and icon grow with their mark at font scales ×1.3 and ×2.0 instead of
 * cutting it (#82), and the window leaves room for the disc's shadow. The window is built from
 * a context at that font scale, so the device's own setting is not changed.
 */
@RunWith(AndroidJUnit4::class)
class BubbleFontScaleTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val pkg = context.packageName
    private var window: BubbleWindow? = null

    @Before
    fun allowDrawingOverOtherApps() {
        SystemDialogs.dismissNotResponding(device)
        OverlayPermissionShell.setAllowed(true)
        device.pressHome()
    }

    @After
    fun removeTheBubble() {
        instrumentation.runOnMainSync { window?.hide() }
        window = null
        OverlayPermissionShell.setAllowed(false)
    }

    @Test
    fun theButtonsAndTheIconHoldTheirMarkAtOnePointThree() = assertMarksFit(1.3f)

    @Test
    fun theButtonsAndTheIconHoldTheirMarkAtTwo() = assertMarksFit(2f)

    @Test
    fun theWindowLeavesRoomForTheDiscShadowBesideTheIcon() {
        show(1f)
        val shadow = context.resources.getDimensionPixelSize(R.dimen.overlay_disc_shadow)
        val icon = find("bubble_icon").visibleBounds
        val group = find("bubble_group").visibleBounds
        // Stuck to the right edge: the screen side of the icon is its left.
        assertTrue("group $group leaves no room for the shadow left of icon $icon", icon.left - group.left >= shadow - 1)
    }

    private fun assertMarksFit(scale: Float) {
        val scaled = show(scale)
        val minButton = context.resources.getDimensionPixelSize(R.dimen.bubble_button_size)
        val minIcon = context.resources.getDimensionPixelSize(R.dimen.bubble_icon_size)
        val ring = context.resources.getDimensionPixelSize(R.dimen.action_accept_ring_width)
        val border = context.resources.getDimensionPixelSize(R.dimen.action_decline_border_width)
        val discRing = context.resources.getDimensionPixelSize(R.dimen.overlay_disc_ring_width)

        val accept = find("bubble_accept").visibleBounds
        val decline = find("bubble_decline").visibleBounds
        val icon = find("bubble_icon").visibleBounds
        val acceptMark = naturalSize(scaled, R.string.bubble_accept_mark)
        val declineMark = naturalSize(scaled, R.string.bubble_decline_mark)
        val iconMark = naturalSize(scaled, R.string.bubble_icon_mark)

        assertTrue("accept $accept at ×$scale", accept.height() >= minButton && accept.width() >= minButton)
        assertTrue("decline $decline at ×$scale", decline.height() >= minButton && decline.width() >= minButton)
        assertTrue("icon $icon at ×$scale", icon.height() >= minIcon)
        assertTrue(
            "✓ needs $acceptMark inside a $ring px ring, accept is $accept at ×$scale",
            accept.height() >= acceptMark.second + 2 * ring && accept.width() >= acceptMark.first + 2 * ring,
        )
        assertTrue(
            "✗ needs $declineMark inside a $border px border, decline is $decline at ×$scale",
            decline.height() >= declineMark.second + 2 * border && decline.width() >= declineMark.first + 2 * border,
        )
        assertTrue(
            "the icon mark needs $iconMark inside a $discRing px ring, the icon is $icon at ×$scale",
            icon.height() >= iconMark.second + 2 * discRing,
        )
    }

    /** Width and height a TextView with the bubble's mark style takes for [text], unconstrained. */
    private fun naturalSize(scaled: Context, text: Int): Pair<Int, Int> {
        val view = TextView(scaled).apply {
            this.text = scaled.getString(text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, MARK_TEXT_SP)
        }
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(unspecified, unspecified)
        return view.measuredWidth to view.measuredHeight
    }

    private fun show(scale: Float): Context {
        val configuration = Configuration(context.resources.configuration).apply { fontScale = scale }
        val scaled = context.createConfigurationContext(configuration)
        instrumentation.runOnMainSync {
            val created = BubbleWindow(context = scaled, windowManager = overlayWindowManager(), onAnswer = {})
            window = created
            created.render(OFFER)
        }
        return scaled
    }

    private fun overlayWindowManager(): WindowManager {
        val windowContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            context.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else {
            context
        }
        return windowContext.getSystemService(WindowManager::class.java)
    }

    private fun find(id: String): UiObject2 =
        device.wait(Until.findObject(By.res(pkg, id)), TIMEOUT_MILLIS) ?: error("$id is not on screen")

    private companion object {
        const val TIMEOUT_MILLIS = 8_000L
        /** BubbleWindow's mark size. */
        const val MARK_TEXT_SP = 22f
        val OFFER = BubbleModel(
            active = true,
            partner = BubblePartner(
                id = "marco",
                name = "Chez Marco",
                offerText = "sandwich",
                parkingInfo = "stationnement souvent disponible",
                distanceMeters = 300,
            ),
            carStopped = false,
            answer = null,
        )
    }
}
