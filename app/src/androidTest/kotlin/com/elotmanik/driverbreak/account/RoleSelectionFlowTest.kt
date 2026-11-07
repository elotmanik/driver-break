package com.elotmanik.driverbreak.account

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.role.RoleSelectionTestTags
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.merchant.MerchantHomeTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** First-launch role selection, writing the profile to the Firestore emulator. */
@RunWith(AndroidJUnit4::class)
class RoleSelectionFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var uid: String

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        uid = EmulatorTestSupport.createSignedInUser()
    }

    @After
    fun tearDown() {
        EmulatorTestSupport.signOut()
    }

    @Test
    fun choosingDriverCreatesDriverProfileAndShowsDriverHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            chooseRole(UserRole.DRIVER)

            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.SCREEN)
            assertEquals("driver", EmulatorTestSupport.profileField(uid, UserFields.ROLE))
        }
    }

    @Test
    fun choosingMerchantCreatesMerchantProfileAndShowsMerchantHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            chooseRole(UserRole.MERCHANT)

            composeRule.waitForTag(MerchantHomeTestTags.SCREEN)
            assertEquals("merchant", EmulatorTestSupport.profileField(uid, UserFields.ROLE))
            assertNull(EmulatorTestSupport.profileField(uid, UserFields.QR_TOKEN))
        }
    }

    @Test
    fun adminRoleIsNotOffered() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(RoleSelectionTestTags.SCREEN)

            composeRule.onNodeWithTag(RoleSelectionTestTags.role(UserRole.DRIVER)).assertExists()
            composeRule.onNodeWithTag(RoleSelectionTestTags.role(UserRole.MERCHANT)).assertExists()
            composeRule.onNodeWithTag(RoleSelectionTestTags.role(UserRole.ADMIN)).assertDoesNotExist()
        }
    }

    @Test
    fun returningUserSkipsRoleSelection() {
        EmulatorTestSupport.createProfile(uid, UserRole.MERCHANT)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(MerchantHomeTestTags.SCREEN)
            composeRule.onNodeWithTag(RoleSelectionTestTags.SCREEN).assertDoesNotExist()
        }
    }

    private fun chooseRole(role: UserRole) {
        composeRule.waitForTag(RoleSelectionTestTags.SCREEN)
        composeRule.onNodeWithTag(RoleSelectionTestTags.role(role)).performScrollTo().performClick()
        composeRule.onNodeWithTag(RoleSelectionTestTags.SUBMIT).performScrollTo().performClick()
    }
}
