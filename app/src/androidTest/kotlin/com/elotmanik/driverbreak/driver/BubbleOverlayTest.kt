package com.elotmanik.driverbreak.driver

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.Point
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubblePartner
import com.elotmanik.driverbreak.driver.bubble.OfferAnswer
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import com.elotmanik.driverbreak.testing.SystemDialogs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * The bubble is a window over other apps, so Compose UI tests cannot see it.
 * UI Automator drives it the way a driver would over a navigation app.
 */
@RunWith(AndroidJUnit4::class)
class BubbleOverlayTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    // The app's own tokens (#82): the same values as the offer screen, see ThemeResourcesTest.
    private val acceptColor = context.getColor(R.color.action_accept)
    private val declineColor = context.getColor(R.color.action_decline)
    private val declineBorderColor = context.getColor(R.color.action_decline_border)
    private val overlay = (context.applicationContext as DriverBreakApplication).container.bubbleOverlay
    private val pkg = context.packageName

    private var model = pendingOffer(carStopped = true)

    @Before
    fun allowDrawingOverOtherApps() {
        SystemDialogs.dismissNotResponding(device)
        OverlayPermissionShell.setAllowed(true)
    }

    @After
    fun removeTheBubble() {
        overlay.update(BubbleModel.inactive())
        device.wait(Until.gone(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS)
        OverlayPermissionShell.setAllowed(false)
        device.pressHome()
    }

    @Test
    fun theBubbleStaysOverWazeOrGoogleMapsWhenEitherIsInstalled() {
        show(pendingOffer(carStopped = true))
        val foreground = openNavigationAppOrHome()

        assertEquals(foreground, device.currentPackageName)
        find("bubble_icon")
        find("bubble_accept")
        find("bubble_decline")
    }

    @Test
    fun acceptSitsAboveTheIconAndDeclineSitsBelowIt() {
        show(pendingOffer(carStopped = false))

        assertButtonOrder()
    }

    @Test
    fun detailsAreShownOnlyWhenTheCarIsStopped() {
        show(pendingOffer(carStopped = false))
        assertNull(device.findObject(By.res(pkg, "bubble_details")))

        show(pendingOffer(carStopped = true))
        val details = device.wait(Until.findObject(By.res(pkg, "bubble_details")), TIMEOUT_MILLIS)
        assertNotNull(details)
        assertTrue(details.text.contains("Chez Marco"))
        assertTrue(details.text.contains("sandwich"))

        show(pendingOffer(carStopped = false))
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_details")), TIMEOUT_MILLIS))
    }

    @Test
    fun answeringHidesBothButtons() {
        show(pendingOffer(carStopped = true))
        find("bubble_accept").click()
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_accept")), TIMEOUT_MILLIS))
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_decline")), TIMEOUT_MILLIS))
        assertNotNull(find("bubble_icon"))

        show(pendingOffer(carStopped = true))
        find("bubble_decline").click()
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_accept")), TIMEOUT_MILLIS))
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_decline")), TIMEOUT_MILLIS))
        assertNull(device.findObject(By.res(pkg, "bubble_details")))
    }

    @Test
    fun eachButtonIsAtLeast48dpAndTheyDifferInShapeAndColor() {
        show(pendingOffer(carStopped = false))
        // Settings hides third-party overlays, so the colors are sampled over the navigation app.
        openNavigationAppOrHome()
        val minPx = context.resources.getDimensionPixelSize(R.dimen.bubble_button_size)
        val accept = find("bubble_accept")
        val decline = find("bubble_decline")
        assertTrue(accept.visibleBounds.width() >= minPx)
        assertTrue(accept.visibleBounds.height() >= minPx)
        assertTrue(decline.visibleBounds.width() >= minPx)
        assertTrue(decline.visibleBounds.height() >= minPx)

        val acceptFill = colorAt(accept, 0.5f, 0.15f)
        val acceptCorner = colorAt(accept, 0.0f, 0.0f)
        val declineFill = colorAt(decline, 0.5f, 0.15f)
        // Inside the 2dp border, at the corner a circle would not reach.
        val declineCorner = colorAt(decline, 0.02f, 0.02f)
        // 1dp inside the outer edge: the 2dp white ring of ✓ and of the disc (#82).
        val oneDp = context.resources.displayMetrics.density
        val acceptRing = colorAt(accept, 0.5f, oneDp / accept.visibleBounds.height())
        val icon = find("bubble_icon")
        val discRing = colorAt(icon, oneDp / icon.visibleBounds.width(), 0.5f)
        assertTrue("accept ring ${hex(acceptRing)} is not white", near(acceptRing, Color.WHITE))
        assertTrue("disc ring ${hex(discRing)} is not white", near(discRing, Color.WHITE))
        assertTrue("accept fill ${hex(acceptFill)} is not the accept token", near(acceptFill, acceptColor))
        assertTrue("decline fill ${hex(declineFill)} is not the decline token", near(declineFill, declineColor))
        assertTrue(
            "accept corner ${hex(acceptCorner)} matches the fill ${hex(acceptFill)}, so it is not a circle",
            differs(acceptCorner, acceptFill),
        )
        assertTrue(
            "decline corner ${hex(declineCorner)} is not the border ${hex(declineBorderColor)}, so it is not a square",
            near(declineCorner, declineBorderColor),
        )
    }

    @Test
    fun tappingTheIconDoesNothingAndDraggingItMovesTheGroup() {
        show(pendingOffer(carStopped = false))
        val answered = AtomicBoolean(false)
        overlay.setAnswerListener { answered.set(true) }
        val before = find("bubble_icon").visibleBounds

        find("bubble_icon").click()
        device.waitForIdle()

        assertFalse(answered.get())
        assertNotNull(find("bubble_accept"))
        assertNotNull(find("bubble_decline"))
        val afterTap = find("bubble_icon").visibleBounds
        assertTrue(abs(afterTap.centerY() - before.centerY()) < TAP_SLOP_PX)

        val dragged = find("bubble_icon")
        val startY = dragged.visibleBounds.centerY()
        // A finger that reaches the status bar parks the group there, and
        // accessibility then cannot see it. Stay a button clear of that bar.
        val above = startY - find("bubble_accept").visibleBounds.top
        val safeTop = systemBar("status_bar_height") + above + EDGE_MARGIN_PX
        val roomAbove = startY - safeTop
        val targetY = if (roomAbove > 120) startY - 120 else startY + 120
        dragged.drag(Point(dragged.visibleBounds.centerX(), targetY), DRAG_SPEED)
        device.waitForIdle()

        // On API 37 the accessibility bounds of an overlay can trail the window
        // after waitForIdle, so wait for them to show the move.
        val afterDrag = waitForIconCenterY("the icon to move more than 80px") { abs(startY - it) > 80 }
        assertTrue(abs(startY - afterDrag) > 80)
        assertButtonOrder()
        assertFalse(answered.get())
    }

    @Test
    fun theGroupMovesSoNeitherButtonIsCutOffAtTheTopOrBottom() {
        // No details, so the group is exactly ✓, icon, ✗. The finger stops on the
        // icon, short of the status and navigation bars, which would open a shade.
        show(pendingOffer(carStopped = false))
        val before = overlayOrigin()
        val statusBar = systemBar("status_bar_height")
        val navigationBar = systemBar("navigation_bar_height")
        val button = context.resources.getDimensionPixelSize(R.dimen.bubble_button_size)
        val icon = context.resources.getDimensionPixelSize(R.dimen.bubble_icon_size)
        val gap = context.resources.getDimensionPixelSize(R.dimen.bubble_gap)

        val above = find("bubble_icon").visibleBounds.centerY() - find("bubble_accept").visibleBounds.top
        dragIconTo(y = statusBar + above - EDGE_MARGIN_PX)
        val top = overlayOrigin()
        assertTrue("drag to the top left the window at ${top.y}, started at ${before.y}", before.y - top.y > 80)
        assertGroupInsideTheScreen(top, statusBar, navigationBar, button, icon, gap)

        // Putting the group against a system bar hides it from accessibility, so
        // the downward drag starts again from the centered bubble.
        overlay.update(BubbleModel.inactive())
        device.wait(Until.gone(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS)
        show(pendingOffer(carStopped = false))
        val centered = overlayOrigin()
        val iconNode = find("bubble_icon")
        val below = find("bubble_decline").visibleBounds.bottom - iconNode.visibleBounds.centerY()
        dragIconTo(y = device.displayHeight - navigationBar - below + EDGE_MARGIN_PX)
        val bottom = overlayOrigin()
        assertTrue("drag to the bottom left the window at ${bottom.y}, started at ${centered.y}", bottom.y - centered.y > 80)
        assertGroupInsideTheScreen(bottom, statusBar, navigationBar, button, icon, gap)
    }

    @Test
    fun theBubbleFirstShowsStuckToTheRightEdgePartlyOutOfTheScreen() {
        show(pendingOffer(carStopped = false))

        assertEquals(rightEdgeX(), waitForOriginX(rightEdgeX()))
        assertButtonsFullyVisible()
    }

    @Test
    fun aReleasedBubbleSticksToTheNearestEdgeAtTheSameHeight() {
        show(pendingOffer(carStopped = false))
        val start = overlayOrigin()

        // Short of the middle: the bubble goes back to the right edge, lower.
        dragIconBy(toX = device.displayWidth * 2 / 3, dy = DRAG_DOWN_PX)
        assertEquals(rightEdgeX(), waitForOriginX(rightEdgeX()))
        val lower = overlayOrigin()
        assertTrue("dropped at ${lower.y}, started at ${start.y}", abs(lower.y - start.y - DRAG_DOWN_PX) < DROP_SLOP_PX)

        // Past the middle: the bubble goes to the left edge.
        dragIconBy(toX = device.displayWidth / 4, dy = 0)
        assertEquals(leftEdgeX(), waitForOriginX(leftEdgeX()))
        val left = overlayOrigin()
        assertTrue("dropped at ${left.y}, started at ${lower.y}", abs(left.y - lower.y) < DROP_SLOP_PX)
        assertButtonsFullyVisible()

        // The buttons still work there.
        find("bubble_accept").click()
        assertTrue(device.wait(Until.gone(By.res(pkg, "bubble_accept")), TIMEOUT_MILLIS))
        assertEquals(leftEdgeX(), waitForOriginX(leftEdgeX()))
    }

    @Test
    fun theDetailsStayOnTheBubblesSideOfTheScreen() {
        show(pendingOffer(carStopped = true))
        val center = device.displayWidth / 2
        val onTheRight = find("bubble_details").visibleBounds
        assertTrue("details ${onTheRight.toShortString()} cross the center $center", onTheRight.left > center)
        assertButtonsFullyVisible()

        dragIconBy(toX = device.displayWidth / 4, dy = 0)
        assertEquals(leftEdgeX(), waitForOriginX(leftEdgeX()))
        val onTheLeft = find("bubble_details").visibleBounds
        assertTrue("details ${onTheLeft.toShortString()} cross the center $center", onTheLeft.right < center)
        assertButtonsFullyVisible()
    }

    private fun overhang(): Int =
        context.resources.getDimensionPixelSize(R.dimen.bubble_icon_size) -
            context.resources.getDimensionPixelSize(R.dimen.bubble_button_size)

    /**
     * The window's left when the group is exactly ✓, icon, ✗ against the right edge. The window
     * starts one shadow width before the icon (#82): the icon itself is where it always was.
     */
    private fun rightEdgeX(): Int =
        device.displayWidth + overhang() - context.resources.getDimensionPixelSize(R.dimen.bubble_icon_size) - shadow()

    /** The window's left when the icon sticks out of the left edge by [overhang]. */
    private fun leftEdgeX(): Int = -overhang() - shadow()

    private fun shadow(): Int = context.resources.getDimensionPixelSize(R.dimen.overlay_disc_shadow)

    private fun waitForOriginX(expected: Int): Int {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        var x = overlayOrigin().x
        while (x != expected && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
            x = overlayOrigin().x
        }
        // The accessibility bounds follow the window, a little later.
        device.waitForIdle()
        return x
    }

    private fun dragIconBy(toX: Int, dy: Int) {
        val icon = find("bubble_icon")
        icon.drag(Point(toX, icon.visibleBounds.centerY() + dy), DRAG_SPEED)
        device.waitForIdle()
    }

    private fun show(next: BubbleModel) {
        model = next
        overlay.setAnswerListener { accepted ->
            model = model.copy(answer = if (accepted) OfferAnswer.Accepted else OfferAnswer.Declined)
            overlay.update(model)
        }
        if (publishAndWaitForIcon() != null) return
        // API 30 can keep this overlay window while its accessibility root becomes
        // null after the contents change (CI run 42625856241). The service has to
        // finish stopping before the next active model, or StateFlow drops the
        // removal and the broken window stays.
        overlay.update(BubbleModel.inactive())
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (overlayServiceRunning() && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
        }
        if (publishAndWaitForIcon() != null) return
        find("bubble_icon")
    }

    private fun publishAndWaitForIcon(): UiObject2? {
        overlay.update(model)
        return device.wait(Until.findObject(By.res(pkg, "bubble_icon")), TIMEOUT_MILLIS)
    }

    private fun overlayServiceRunning(): Boolean =
        shell("dumpsys activity services ${context.packageName}").contains("BubbleOverlayService")

    /**
     * Settings sets hide-non-system-overlays, so a bubble that is up over Maps
     * disappears there. Waze or Maps is the real case; Home is the stand-in when
     * neither navigation app can come to the front.
     */
    private fun openNavigationAppOrHome(): String {
        for (packageName in listOf("com.waze", "com.google.android.apps.maps")) {
            if (openPackage(packageName)) return packageName
        }
        device.pressHome()
        val leftTheApp = device.wait({ it.currentPackageName != pkg }, TIMEOUT_MILLIS) == true
        check(leftTheApp) { "Home did not cover $pkg (still ${device.currentPackageName})" }
        return device.currentPackageName
    }

    private fun openPackage(packageName: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        SystemDialogs.grantFirstLaunchPermissions(packageName)
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return device.wait({ it.currentPackageName == packageName }, TIMEOUT_MILLIS) == true
    }

    private fun overlayOrigin(): Point {
        val dump = shell("dumpsys window windows")
        val marker = dump.indexOf("Bulle Driver Break")
        check(marker >= 0) { "The bubble window is not attached" }
        val slice = dump.substring(marker, (marker + 800).coerceAtMost(dump.length))
        val match = Regex("""\((-?\d+),(-?\d+)\)\(wrapxwrap\)""").find(slice)
            ?: error("The bubble window has no position in: $slice")
        return Point(match.groupValues[1].toInt(), match.groupValues[2].toInt())
    }

    private fun assertGroupInsideTheScreen(
        origin: Point,
        statusBar: Int,
        navigationBar: Int,
        button: Int,
        icon: Int,
        gap: Int,
    ) {
        val groupHeight = button + gap + icon + gap + button
        val groupBottom = origin.y + groupHeight
        assertTrue(
            "window top ${origin.y} is under the status bar $statusBar",
            origin.y >= statusBar - 1,
        )
        assertTrue(
            "window bottom $groupBottom crosses the navigation bar",
            groupBottom <= device.displayHeight - navigationBar + 1,
        )
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("The display could not be captured")
        val scale = bitmap.height.toFloat() / device.displayHeight.coerceAtLeast(1)
        val minPx = (button * scale * 0.7f).toInt()
        val minRun = (button * scale * 0.45f).toInt()
        // A mark row leaves less than minRun of fill on either side of the glyph, so the patch may
        // skip up to a button's height. The icon between the buttons is taller than that.
        val maxGap = (button * scale).toInt()
        // The fills are flat, so a tight tolerance: the pale decline (#82) is otherwise within
        // COLOR_TOLERANCE of a light wallpaper, which then passes for the button.
        val accept = colorBlob(bitmap, minRun, maxGap) { near(it, acceptColor, FILL_TOLERANCE) }
        val decline = colorBlob(bitmap, minRun, maxGap) { near(it, declineColor, FILL_TOLERANCE) }
        assertTrue("accept is ${accept.width()}x${accept.height()}", accept.width() >= minPx && accept.height() >= minPx)
        assertTrue("decline is ${decline.width()}x${decline.height()}", decline.width() >= minPx && decline.height() >= minPx)
        assertTrue("accept ${accept.toShortString()} is off the screen", accept.top >= 0 && accept.bottom <= bitmap.height)
        assertTrue("decline ${decline.toShortString()} is off the screen", decline.top >= 0 && decline.bottom <= bitmap.height)
        assertTrue("accept bottom ${accept.bottom} is not above decline top ${decline.top}", accept.bottom <= decline.top + 8)
    }

    /** The first solid patch of [matches] on the right of the screen, top to bottom. */
    private fun colorBlob(
        bitmap: android.graphics.Bitmap,
        minRun: Int,
        maxGap: Int,
        matches: (Int) -> Boolean,
    ): android.graphics.Rect {
        var top = -1
        var bottom = -1
        var left = bitmap.width
        var right = -1
        var gap = 0
        val startX = bitmap.width * 2 / 3
        var y = 0
        while (y < bitmap.height) {
            var run = 0
            var runStart = startX
            var best = 0
            var bestStart = startX
            var x = startX
            while (x < bitmap.width) {
                if (matches(bitmap.getPixel(x, y))) {
                    if (run == 0) runStart = x
                    run += 2
                    if (run > best) {
                        best = run
                        bestStart = runStart
                    }
                } else {
                    run = 0
                }
                x += 2
            }
            if (best >= minRun) {
                if (top < 0) top = y
                bottom = y
                gap = 0
                if (bestStart < left) left = bestStart
                if (bestStart + best > right) right = bestStart + best
            } else if (top >= 0) {
                // The glyph is not the fill, so a few rows in the middle do not match.
                gap += 2
                if (gap > maxGap) break
            }
            y += 2
        }
        check(top >= 0) { "No matching patch on the right of the screen" }
        return android.graphics.Rect(left, top, right, bottom + 2)
    }

    private fun systemBar(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else EDGE_MARGIN_PX
    }

    private fun dragIconTo(y: Int) {
        val icon = find("bubble_icon")
        icon.drag(Point(icon.visibleBounds.centerX(), y), DRAG_SPEED)
        device.waitForIdle()
    }

    private fun assertButtonsFullyVisible() {
        val minPx = context.resources.getDimensionPixelSize(R.dimen.bubble_button_size)
        listOf("bubble_accept", "bubble_decline").forEach { id ->
            val bounds = find(id).visibleBounds
            assertTrue("$id is ${bounds.width()}x${bounds.height()}, under ${minPx}px", bounds.width() >= minPx && bounds.height() >= minPx)
        }
    }

    /** Polls the icon's on-screen center until [condition] holds, and returns the last one read. */
    private fun waitForIconCenterY(description: String, condition: (Int) -> Boolean): Int {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        var centerY = find("bubble_icon").visibleBounds.centerY()
        while (!condition(centerY) && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
            centerY = find("bubble_icon").visibleBounds.centerY()
        }
        if (!condition(centerY)) android.util.Log.w("BubbleOverlayTest", "Timed out waiting for $description")
        return centerY
    }

    private fun assertButtonOrder() {
        val accept = find("bubble_accept").visibleBounds
        val icon = find("bubble_icon").visibleBounds
        val decline = find("bubble_decline").visibleBounds
        val gap = context.resources.getDimensionPixelSize(R.dimen.bubble_gap) + 8
        assertTrue(accept.bottom <= icon.top + gap)
        assertTrue(icon.bottom <= decline.top + gap)
        assertTrue(accept.top < icon.top)
        assertTrue(icon.top < decline.top)
    }

    private fun find(id: String): UiObject2 {
        device.wait(Until.findObject(By.res(pkg, id)), TIMEOUT_MILLIS)?.let { return it }
        // On API 30, a package change of the Google app (the Pixel Launcher
        // restarts with it) can freeze the accessibility copy of this window:
        // it keeps the bounds it had before a drag and loses its root, while
        // the window manager shows the moved window. Nothing refreshes that
        // copy until the windows change again (CI run 43314201302).
        // Restarting window tracking rebuilds it from the window manager.
        val rebuilt = rebuildAccessibilityWindows()
        device.wait(Until.findObject(By.res(pkg, id)), TIMEOUT_MILLIS)?.let { return it }
        val windows = instrumentation.uiAutomation.windows.joinToString { window ->
            val root = window.root
            val type = when (window.type) {
                AccessibilityWindowInfo.TYPE_APPLICATION -> "app"
                AccessibilityWindowInfo.TYPE_SYSTEM -> "system"
                else -> "type${window.type}"
            }
            "$type \"${window.title}\" layer=${window.layer} root=${root != null}"
        }
        val services = shell("dumpsys activity services ${context.packageName}")
            .lineSequence()
            .filter { line ->
                line.contains("BubbleOverlay") || line.contains("isForeground") || line.contains("app=")
            }
            .take(8)
            .joinToString(" | ")
        val dump = shell("dumpsys window windows")
        val owner = dump.indexOf("package=${context.packageName} appop=SYSTEM_ALERT_WINDOW")
        val frames = if (owner < 0) {
            "no overlay window"
        } else {
            dump.substring((owner - 700).coerceAtLeast(0), (owner + 400).coerceAtMost(dump.length))
                .lineSequence()
                .filter { line ->
                    line.contains("Window{") || line.contains("mFrame=") ||
                        line.contains("mShown") || line.contains("ty=")
                }
                .take(12)
                .joinToString(" | ")
        }
        error(
            "The bubble has no $id, even after rebuilding the accessibility windows (rebuilt=$rebuilt). " +
                "Windows: $windows. Service: $services. Frames: $frames",
        )
    }

    /**
     * Turns window retrieval off and back on for UI Automator's accessibility
     * connection. Accessibility then stops tracking windows and starts again
     * from what the window manager shows now, instead of a frozen copy.
     */
    private fun rebuildAccessibilityWindows(): Boolean {
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo ?: return false
        val flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        try {
            info.flags = flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv()
            automation.serviceInfo = info
        } finally {
            // UI Automator reads windows through this flag, so it always comes back.
            info.flags = flags
            automation.serviceInfo = info
        }
        return true
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { stream -> stream.readBytes().toString(Charsets.UTF_8) }

    private fun colorAt(node: UiObject2, xFraction: Float, yFraction: Float): Int {
        device.waitForIdle()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("The display could not be captured")
        val bounds = node.visibleBounds
        val scaleX = bitmap.width.toFloat() / device.displayWidth.coerceAtLeast(1)
        val scaleY = bitmap.height.toFloat() / device.displayHeight.coerceAtLeast(1)
        val x = ((bounds.left + bounds.width() * xFraction) * scaleX).toInt().coerceIn(0, bitmap.width - 1)
        val y = ((bounds.top + bounds.height() * yFraction) * scaleY).toInt().coerceIn(0, bitmap.height - 1)
        return bitmap.getPixel(x, y)
    }

    private fun differs(first: Int, second: Int): Boolean {
        val distance = abs(Color.red(first) - Color.red(second)) +
            abs(Color.green(first) - Color.green(second)) +
            abs(Color.blue(first) - Color.blue(second))
        return distance > COLOR_DISTANCE
    }

    private fun near(color: Int, target: Int, tolerance: Int = COLOR_TOLERANCE): Boolean {
        return abs(Color.red(color) - Color.red(target)) < tolerance &&
            abs(Color.green(color) - Color.green(target)) < tolerance &&
            abs(Color.blue(color) - Color.blue(target)) < tolerance
    }

    private fun hex(color: Int) = "#%08X".format(color)

    private fun pendingOffer(carStopped: Boolean) = BubbleModel(
        active = true,
        partner = BubblePartner(
            id = "marco",
            name = "Chez Marco",
            offerText = "sandwich",
            parkingInfo = "stationnement souvent disponible",
            distanceMeters = 300,
        ),
        carStopped = carStopped,
        answer = null,
    )

    private companion object {
        const val TIMEOUT_MILLIS = 8_000L
        const val POLL_INTERVAL_MILLIS = 100L
        const val DRAG_SPEED = 400
        const val TAP_SLOP_PX = 24
        const val EDGE_MARGIN_PX = 24
        const val DRAG_DOWN_PX = 150
        const val DROP_SLOP_PX = 40
        const val COLOR_DISTANCE = 80
        const val COLOR_TOLERANCE = 36
        const val FILL_TOLERANCE = 12
    }
}
