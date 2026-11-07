package com.elotmanik.driverbreak.account

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.account.role.RoleSelectionTestTags
import com.elotmanik.driverbreak.account.signin.SignInTestTags
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.waitForNode
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Signing out and in as another user in the same Activity, as on a shared
 * phone: the new user must never see the previous user's state.
 */
@RunWith(AndroidJUnit4::class)
class SessionSwitchFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
    }

    @After
    fun tearDown() {
        EmulatorTestSupport.signOut()
    }

    @Test
    fun secondDriverInSameSessionSeesTheirOwnQrCode() {
        val secondEmail = EmulatorTestSupport.uniqueEmail()
        val secondUid = EmulatorTestSupport.createSignedInUser(secondEmail)
        EmulatorTestSupport.createProfile(secondUid, UserRole.DRIVER)
        EmulatorTestSupport.signOut()
        val firstUid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(firstUid, UserRole.DRIVER)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverQrTestTags.QR_CODE)
            signOutAndSignInAs(secondEmail)

            composeRule.waitForTagOrFailOnError(DriverQrTestTags.QR_CODE)
            EmulatorTestSupport.waitFor("a token for the second driver") {
                EmulatorTestSupport.profileField(secondUid, UserFields.QR_TOKEN) != null
            }
            assertNotNull(EmulatorTestSupport.profileField(secondUid, UserFields.QR_TOKEN))
        }
    }

    @Test
    fun newUserInSameSessionDoesNotSeePreviousName() {
        val secondEmail = EmulatorTestSupport.uniqueEmail()
        EmulatorTestSupport.createSignedInUser(secondEmail)
        EmulatorTestSupport.signOut()
        val firstEmail = EmulatorTestSupport.uniqueEmail()
        EmulatorTestSupport.createSignedInUser(firstEmail)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(RoleSelectionTestTags.SCREEN)
            composeRule.onNodeWithTag(RoleSelectionTestTags.NAME)
                .assertTextContains(firstEmail.substringBefore('@'))

            signOutAndSignInAs(secondEmail)

            composeRule.waitForNode(hasText(secondEmail.substringBefore('@')))
            composeRule.onNodeWithTag(RoleSelectionTestTags.NAME)
                .assertTextContains(secondEmail.substringBefore('@'))
        }
    }

    private fun signOutAndSignInAs(email: String) {
        composeRule.onNodeWithTag(CommonTestTags.SIGN_OUT).performScrollTo().performClick()
        composeRule.waitForTag(SignInTestTags.SCREEN)
        composeRule.onNodeWithTag(SignInTestTags.EMAIL).performTextInput(email)
        composeRule.onNodeWithTag(SignInTestTags.PASSWORD).performTextInput(EmulatorTestSupport.PASSWORD)
        composeRule.onNodeWithTag(SignInTestTags.SUBMIT).performScrollTo().performClick()
    }
}
