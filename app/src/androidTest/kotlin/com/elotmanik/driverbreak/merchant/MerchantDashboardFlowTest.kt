package com.elotmanik.driverbreak.merchant

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardTestTags
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpTestTags
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.SeedRestaurant
import com.elotmanik.driverbreak.testing.SeedVisit
import com.elotmanik.driverbreak.testing.waitForTag
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Merchant dashboard against the Firebase emulators: today's offer and the visit count.
 * The restaurant is seeded because merchant sign-up (#9) is not on this branch.
 */
@RunWith(AndroidJUnit4::class)
class MerchantDashboardFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var uid: String
    private var restaurantId: String = ""
    private val visitIds = mutableListOf<String>()
    private var otherRestaurantId: String = ""

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.MERCHANT)
        restaurantId = "resto-${UUID.randomUUID()}"
    }

    @After
    fun tearDown() {
        if (restaurantId.isNotEmpty()) EmulatorFirestoreAdmin.deleteRestaurant(restaurantId)
        if (otherRestaurantId.isNotEmpty()) EmulatorFirestoreAdmin.deleteRestaurant(otherRestaurantId)
        visitIds.forEach { EmulatorFirestoreAdmin.deleteVisit(it) }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun merchantWithoutRestaurantSeesTheSignUpInsteadOfAnEmptyDashboard() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTag(MerchantSignUpTestTags.SCREEN)
            composeRule.onNodeWithTag(MerchantHomeTestTags.SCREEN).assertExists()
            composeRule.onNodeWithTag(MerchantDashboardTestTags.SCREEN).assertDoesNotExist()
        }
    }

    @Test
    fun merchantTurnsTodaysOfferOffAndOn() {
        seedRestaurant(offerActive = true)

        ActivityScenario.launch(MainActivity::class.java).use {
            val switch = MerchantDashboardTestTags.offerSwitch(restaurantId)
            composeRule.waitForTag(switch)
            composeRule.onNodeWithTag(switch).performScrollTo().assertIsOn()

            composeRule.onNodeWithTag(switch).performClick()
            EmulatorTestSupport.waitFor("offer turned off") {
                EmulatorTestSupport.restaurantField(restaurantId, RestaurantFields.OFFER_ACTIVE) == false
            }
            composeRule.onNodeWithTag(switch).assertIsOff()

            composeRule.onNodeWithTag(switch).performClick()
            EmulatorTestSupport.waitFor("offer turned on") {
                EmulatorTestSupport.restaurantField(restaurantId, RestaurantFields.OFFER_ACTIVE) == true
            }
            composeRule.onNodeWithTag(switch).assertIsOn()
        }
    }

    @Test
    fun merchantEditsTheOfferLine() {
        seedRestaurant(offerText = "café offert")

        ActivityScenario.launch(MainActivity::class.java).use {
            val field = MerchantDashboardTestTags.offerText(restaurantId)
            composeRule.waitForTag(field)
            composeRule.onNodeWithTag(field).performScrollTo().performTextReplacement("sandwich offert")
            composeRule.onNodeWithTag(MerchantDashboardTestTags.saveOffer(restaurantId))
                .performScrollTo()
                .performClick()

            EmulatorTestSupport.waitFor("offer line saved") {
                EmulatorTestSupport.restaurantField(restaurantId, RestaurantFields.OFFER_TEXT) == "sandwich offert"
            }
            composeRule.onNodeWithTag(field).assert(hasEditableText("sandwich offert"))
        }
    }

    @Test
    fun merchantSeesTheVisitCountForTheirRestaurant() {
        seedRestaurant()
        seedVisit(restaurantId)
        seedVisit(restaurantId)
        otherRestaurantId = "other-${UUID.randomUUID()}"
        EmulatorFirestoreAdmin.createRestaurant(
            SeedRestaurant(
                id = otherRestaurantId,
                name = "Autre",
                latitude = 48.86,
                longitude = 2.35,
                geohash = "u09tvw0f",
                offerText = "ailleurs",
                ownerUid = "someone-else",
            ),
        )
        seedVisit(otherRestaurantId)

        ActivityScenario.launch(MainActivity::class.java).use {
            val count = MerchantDashboardTestTags.visitCount(restaurantId)
            composeRule.waitForTag(count)
            composeRule.onNodeWithTag(count).performScrollTo().assertTextEquals("2 visites")
        }
    }

    /** Compares the characters only. The field's [AnnotatedString] can carry styles, so value equality is not the text. */
    private fun hasEditableText(text: String): SemanticsMatcher =
        SemanticsMatcher("EditableText is $text") { node ->
            node.config.getOrNull(SemanticsProperties.EditableText)?.text == text
        }

    private fun seedRestaurant(offerText: String = "café offert", offerActive: Boolean = true) {
        EmulatorFirestoreAdmin.createRestaurant(
            SeedRestaurant(
                id = restaurantId,
                name = "Chez Marco",
                latitude = 48.8566,
                longitude = 2.3522,
                geohash = "u09tvw0f",
                offerText = offerText,
                offerActive = offerActive,
                validated = true,
                ownerUid = uid,
            ),
        )
    }

    private fun seedVisit(forRestaurant: String) {
        val id = "visit-${UUID.randomUUID()}"
        EmulatorFirestoreAdmin.createVisit(
            SeedVisit(
                id = id,
                restaurantId = forRestaurant,
                scannedByUid = uid,
            ),
        )
        visitIds += id
    }
}
