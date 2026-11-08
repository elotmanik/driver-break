package com.elotmanik.driverbreak.driver

import android.Manifest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import com.elotmanik.driverbreak.testing.openDriverQrCode
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The driver home in the real app, with the real location provider in mock mode. */
@RunWith(AndroidJUnit4::class)
class DriverHomeFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val mockLocation by lazy { MockLocation() }

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
        mockLocation.start()
        // The search asks for the microphone too. Granted, so no dialog covers the app.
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
    fun driverActivatesTheSearchAndStopsWhenNoPartnerIsInRange() {
        ActivityScenario.launch(MainActivity::class.java).use {
            startSearchAndWaitForNoPartner()

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
        }
    }

    @Test
    fun turningLocationOffEndsTheSearchAndTheDriverCanRetry() {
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

    private fun startSearchAndWaitForNoPartner() {
        composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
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
}
