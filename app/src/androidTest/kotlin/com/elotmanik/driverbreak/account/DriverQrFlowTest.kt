package com.elotmanik.driverbreak.account

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.account.qr.QrCodeContent
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.openDriverQrCode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The driver's QR code, with tokens issued by the issueQrToken function in the emulator. */
@RunWith(AndroidJUnit4::class)
class DriverQrFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var uid: String
    private lateinit var email: String

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        email = EmulatorTestSupport.uniqueEmail()
        uid = EmulatorTestSupport.createSignedInUser(email)
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
    }

    @After
    fun tearDown() {
        EmulatorTestSupport.signOut()
    }

    @Test
    fun driverSeesQrCodeHoldingRandomToken() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()

            val token = storedToken()
            assertTrue("token format: $token", TOKEN_PATTERN.matches(token))
            waitForDisplayedToken(token)
            assertEquals(token, displayedToken())
            assertFalse(token.contains(uid))
            assertFalse(token.contains(email.substringBefore('@')))
        }
    }

    @Test
    fun openingTheScreenAgainKeepsTheIssuedToken() {
        val token = ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()
            val issued = storedToken()
            waitForDisplayedToken(issued)

            // A newer profile snapshot, while this screen is open, must not mint a replacement.
            EmulatorTestSupport.updateOwnName(uid, "Renamed driver")
            EmulatorTestSupport.waitFor("the renamed profile") {
                EmulatorTestSupport.profileField(uid, UserFields.NAME) == "Renamed driver" &&
                    storedTokenOrNull() == issued
            }
            issued
        }

        // A new activity has a new ViewModel. It must show the token already stored.
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()
            assertEquals(token, storedToken())
            waitForDisplayedToken(token)
            assertEquals(token, displayedToken())
        }
    }

    @Test
    fun regeneratingReplacesTheToken() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()
            val firstToken = storedToken()
            // As if the minimum interval between two tokens had passed.
            EmulatorTestSupport.backdateQrTokenIssue(uid)

            composeRule.onNodeWithTag(DriverQrTestTags.REGENERATE).performScrollTo().performClick()

            EmulatorTestSupport.waitFor("a new token") { storedTokenOrNull() != firstToken }
            val secondToken = storedToken()
            assertNotEquals(firstToken, secondToken)

            // The code on screen must change too, not only the stored token.
            waitForDisplayedToken(secondToken)
            assertEquals(secondToken, displayedToken())
        }
    }

    @Test
    fun regeneratingRightAfterAnIssueAsksToWaitAndKeepsTheToken() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()
            val firstToken = storedToken()
            waitForDisplayedToken(firstToken)

            composeRule.onNodeWithTag(DriverQrTestTags.REGENERATE).performScrollTo().performClick()

            val tooSoon = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.error_too_soon)
            composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
                composeRule.onAllNodesWithText(tooSoon).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(firstToken, storedToken())
            assertEquals(firstToken, displayedToken())
        }
    }

    private fun displayedToken(): String? =
        composeRule.onAllNodesWithTag(DriverQrTestTags.QR_CODE).fetchSemanticsNodes()
            .firstOrNull()?.config?.getOrElseNullable(QrCodeContent) { null }

    private fun waitForDisplayedToken(token: String) {
        composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) { displayedToken() == token }
    }

    private fun storedTokenOrNull(): String? =
        EmulatorTestSupport.profileField(uid, UserFields.QR_TOKEN) as? String

    private fun storedToken(): String {
        EmulatorTestSupport.waitFor("a stored token") { storedTokenOrNull() != null }
        return requireNotNull(storedTokenOrNull())
    }

    private companion object {
        /** 32 random bytes in base64url, as issued by the Cloud Function. */
        val TOKEN_PATTERN = Regex("^[A-Za-z0-9_-]{43}$")
    }
}
