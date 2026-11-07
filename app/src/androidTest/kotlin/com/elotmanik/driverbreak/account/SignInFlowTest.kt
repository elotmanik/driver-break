package com.elotmanik.driverbreak.account

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.role.RoleSelectionTestTags
import com.elotmanik.driverbreak.account.signin.SignInTestTags
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.waitForTag
import com.google.firebase.auth.FirebaseAuth
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sign-in with email and password, through the real screens and the Auth emulator. */
@RunWith(AndroidJUnit4::class)
class SignInFlowTest {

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
    fun newUserCreatesAccountWithEmailAndReachesRoleSelection() {
        val email = EmulatorTestSupport.uniqueEmail()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(SignInTestTags.SCREEN)
            composeRule.onNodeWithTag(SignInTestTags.TOGGLE_MODE).performScrollTo().performClick()
            enterCredentials(email, EmulatorTestSupport.PASSWORD)

            composeRule.waitForTag(RoleSelectionTestTags.SCREEN)
            assertEquals(email, FirebaseAuth.getInstance().currentUser?.email)
        }
    }

    @Test
    fun existingUserSignsInWithEmailAndPassword() {
        val email = EmulatorTestSupport.uniqueEmail()
        val uid = EmulatorTestSupport.createSignedInUser(email)
        EmulatorTestSupport.signOut()

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(SignInTestTags.SCREEN)
            enterCredentials(email, EmulatorTestSupport.PASSWORD)

            composeRule.waitForTag(RoleSelectionTestTags.SCREEN)
            assertEquals(uid, FirebaseAuth.getInstance().currentUser?.uid)
        }
    }

    @Test
    fun wrongPasswordShowsErrorAndStaysSignedOut() {
        val email = EmulatorTestSupport.uniqueEmail()
        EmulatorTestSupport.createSignedInUser(email)
        EmulatorTestSupport.signOut()

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(SignInTestTags.SCREEN)
            enterCredentials(email, "wrong-password")

            composeRule.waitForTag(CommonTestTags.ERROR_MESSAGE)
            composeRule.onNodeWithTag(SignInTestTags.SCREEN).assertExists()
            assertEquals(null, FirebaseAuth.getInstance().currentUser)
        }
    }

    @Test
    fun signingOutFromRoleSelectionReturnsToSignIn() {
        EmulatorTestSupport.createSignedInUser()

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(RoleSelectionTestTags.SCREEN)
            composeRule.onNodeWithTag(CommonTestTags.SIGN_OUT).performScrollTo().performClick()

            composeRule.waitForTag(SignInTestTags.SCREEN)
            assertEquals(null, FirebaseAuth.getInstance().currentUser)
        }
    }

    private fun enterCredentials(email: String, password: String) {
        composeRule.onNodeWithTag(SignInTestTags.EMAIL).performTextInput(email)
        composeRule.onNodeWithTag(SignInTestTags.PASSWORD).performTextInput(password)
        composeRule.onNodeWithTag(SignInTestTags.SUBMIT).performScrollTo().performClick()
    }
}
