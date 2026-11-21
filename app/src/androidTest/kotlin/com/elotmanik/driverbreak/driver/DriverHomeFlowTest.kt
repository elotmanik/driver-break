package com.elotmanik.driverbreak.driver

import android.Manifest
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.SearchServiceProbe
import com.elotmanik.driverbreak.testing.SystemDialogs
import com.elotmanik.driverbreak.testing.allowNotifications
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import com.elotmanik.driverbreak.testing.notificationsNotAllowedYet
import com.elotmanik.driverbreak.testing.openDriverQrCode
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

/**
 * The driver home in the real app, with the real location provider in mock mode.
 *
 * The notification tests (#64) answer the real system dialog. Android kills the
 * app when a granted runtime permission is revoked, so notifications cannot be
 * reset during a run: the tests run in name order, the refusal first, and the
 * other tests allow notifications themselves. A test that finds them already
 * allowed by an earlier class is skipped, never passed.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DriverHomeFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val mockLocation by lazy { MockLocation() }
    private val device by lazy { UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()) }

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
        mockLocation.start()
        // The search asks for the microphone too. Granted, so the only dialog left is
        // the notification request, which the tests below answer or allow beforehand.
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
    }

    @After
    fun tearDown() {
        // Also runs when setUp skipped the test, before mock mode was turned on.
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            mockLocation.stop()
        }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun aDriverWhoRefusesNotificationsStillSearchesAndTheServiceStopsWithTheSearch() {
        assumeNotificationsCanBeAsked()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()

            // Location and the microphone are granted, so the dialog asks for notifications only.
            answerNotificationRequest(allow = false)
            waitForNoPartner()
            assertTrue("Notifications were allowed", notificationsNotAllowedYet())
            waitUntil("the location service to run with notifications refused") { SearchServiceProbe.serviceRunning() }

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
            waitUntil("the location service to stop with the search") { !SearchServiceProbe.serviceRunning() }
        }
    }

    @Test
    fun anAllowedNotificationIsShownForTheWholeSearchAndRemovedWhenItEnds() {
        assumeNotificationsCanBeAsked()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()

            // A new session: the refusal in the test before is asked again once.
            answerNotificationRequest(allow = true)
            waitForNoPartner()
            assertFalse("Notifications were not allowed", notificationsNotAllowedYet())
            waitUntil("the search notification to show") { SearchServiceProbe.notificationShown() }

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
            waitUntil("the location service to stop with the search") { !SearchServiceProbe.serviceRunning() }
            waitUntil("the search notification to be removed") { !SearchServiceProbe.notificationShown() }
        }
    }

    @Test
    fun belowAndroid13TheSearchShowsItsNotificationWithoutAsking() {
        assumeTrue(
            "Notifications are a runtime permission from API 33",
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            startSearchAndWaitForNoPartner()

            assertNull("A permission dialog was shown", device.findObject(By.pkg(PERMISSION_CONTROLLER)))
            waitUntil("the search notification to show") { SearchServiceProbe.notificationShown() }

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
            waitUntil("the search notification to be removed") { !SearchServiceProbe.notificationShown() }
        }
    }

    @Test
    fun driverActivatesTheSearchAndStopsWhenNoPartnerIsInRange() {
        allowNotifications()
        ActivityScenario.launch(MainActivity::class.java).use {
            startSearchAndWaitForNoPartner()

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
        }
    }

    @Test
    fun turningLocationOffEndsTheSearchAndTheDriverCanRetry() {
        allowNotifications()
        ActivityScenario.launch(MainActivity::class.java).use {
            startSearchAndWaitForNoPartner()

            mockLocation.setLocationEnabled(false)
            composeRule.waitForTag(CommonTestTags.ERROR_MESSAGE)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).assertExists()

            mockLocation.setLocationEnabled(true)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
            composeRule.waitForTag(DriverHomeTestTags.STOP_SEARCH)
        }
    }

    @Test
    fun driverOpensTheQrCodeAndComesBack() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()

            composeRule.onNodeWithTag(CommonTestTags.BACK).performScrollTo().performClick()

            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverQrTestTags.QR_CODE).assertDoesNotExist()
        }
    }

    /**
     * The v2 Compose rules run effects only when the test syncs with Compose, and
     * UI Automator does not: waiting for idle lets the screen launch the request
     * before the dialog is looked for. Fails with what was on screen and the
     * permission's state when no dialog came up.
     */
    private fun answerNotificationRequest(allow: Boolean) {
        composeRule.waitForIdle()
        if (SystemDialogs.answerPermissionDialog(device, allow)) return
        // No Compose hierarchy is found while another window covers the app.
        val searching = runCatching {
            composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.STOP_SEARCH)).fetchSemanticsNodes().isNotEmpty()
        }.getOrElse { "unknown, the app is covered" }
        val hierarchy = ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString()
            .lineSequence()
            .mapNotNull { PACKAGE_ATTRIBUTE.find(it)?.groupValues?.get(1) }
            .toSet()
        throw AssertionError(
            "No notification request on API ${Build.VERSION.SDK_INT}: searching=$searching, " +
                "notAllowedYet=${notificationsNotAllowedYet()}, packages on screen=$hierarchy, " +
                "permission state=${shell("dumpsys package ${BuildConfig.APPLICATION_ID}").lineSequence()
                    .filter { "POST_NOTIFICATIONS" in it }.joinToString(" | ") { it.trim() }}",
        )
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
    ).use { it.readBytes().decodeToString() }

    /** On API 33 and up, with notifications neither allowed nor refused for good. */
    private fun assumeNotificationsCanBeAsked() {
        assumeTrue(
            "Notifications are a runtime permission from API 33",
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        )
        assumeTrue("Notifications were already allowed earlier in this run", notificationsNotAllowedYet())
    }

    private fun waitUntil(description: String, condition: () -> Boolean) {
        composeRule.waitUntil(description, EmulatorTestSupport.TIMEOUT_MILLIS, condition)
    }

    private fun startSearchAndWaitForNoPartner() {
        composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
        waitForNoPartner()
    }

    private fun waitForNoPartner() {
        composeRule.waitForTag(DriverHomeTestTags.STOP_SEARCH)
        composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
            mockLocation.send()
            val errors = composeRule.onAllNodes(hasTestTag(CommonTestTags.ERROR_MESSAGE)).fetchSemanticsNodes()
            if (errors.isNotEmpty()) {
                throw AssertionError("The partner search failed before a position result was shown")
            }
            if (composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.PARTNER_FOUND)).fetchSemanticsNodes().isNotEmpty()) {
                throw AssertionError("Expected no partner around the default test position")
            }
            composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.NO_PARTNER)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        val PERMISSION_CONTROLLER: Pattern = Pattern.compile(".*permissioncontroller")
        val PACKAGE_ATTRIBUTE = Regex("package=\"([^\"]+)\"")
    }
}
