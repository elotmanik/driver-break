package com.elotmanik.driverbreak.driver

import android.Manifest
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.allowNotifications
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import com.elotmanik.driverbreak.testing.SeedRestaurant
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * The driver search against the Firestore emulator.
 *
 * The nearest validated partner with an active offer, inside 200 to 500 meters,
 * is shown. A closer restaurant is ignored when it is inside 200 meters, past
 * 500 meters, not validated, without an active offer, or stored under a geohash
 * outside the query bounds.
 */
@RunWith(AndroidJUnit4::class)
class PartnerSearchFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val mockLocation by lazy { MockLocation() }
    private val ids = mutableListOf<String>()

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
        seedPartners()
        mockLocation.start()
        // The search asks for the microphone and, from API 33, notifications too (#64).
        // Granted, so no dialog covers the app.
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
        allowNotifications()
    }

    @After
    fun tearDown() {
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            mockLocation.stop()
            ids.forEach { id -> EmulatorFirestoreAdmin.deleteRestaurant(id) }
        }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun driverFindsTheNearestValidatedPartnerInRange() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
            composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
                mockLocation.send(ORIGIN_LATITUDE, ORIGIN_LONGITUDE)
                val errors = composeRule.onAllNodes(hasTestTag(CommonTestTags.ERROR_MESSAGE)).fetchSemanticsNodes()
                if (errors.isNotEmpty()) {
                    throw AssertionError("The partner search failed")
                }
                composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.PARTNER_FOUND)).fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag(DriverHomeTestTags.PARTNER_FOUND)
                .assertTextContains("Chez Marco", substring = true)
            composeRule.onNodeWithText("sandwich et boisson à 7 euros", substring = true).assertExists()
            composeRule.onNodeWithText("stationnement souvent disponible", substring = true).assertExists()
            listOf("Trop près", "Plus loin", "Trop loin", "Mauvais hash", "Pas validé", "Offre éteinte").forEach { name ->
                composeRule.onNodeWithText(name, substring = true).assertDoesNotExist()
            }
        }
    }

    private fun seedPartners() {
        val winner = place("marco", "Chez Marco", northMeters = 300.0, offerText = "sandwich et boisson à 7 euros")
        val decoys = listOf(
            place("close", "Trop près", northMeters = 80.0, offerText = "trop près"),
            place("farther", "Plus loin", northMeters = 450.0, offerText = "plus loin"),
            place("outside", "Trop loin", northMeters = 900.0, offerText = "trop loin"),
            place("bad-hash", "Mauvais hash", eastMeters = 250.0, offerText = "mauvais hash", geohash = "zzzzzzzzzz"),
            place("pending", "Pas validé", eastMeters = 220.0, offerText = "pas validé", validated = false),
            place("offer-off", "Offre éteinte", eastMeters = -220.0, offerText = "offre éteinte", offerActive = false),
        )
        (decoys + winner).forEach { restaurant ->
            ids += restaurant.id
            EmulatorFirestoreAdmin.createRestaurant(restaurant)
        }
    }

    private fun place(
        slug: String,
        name: String,
        northMeters: Double = 0.0,
        eastMeters: Double = 0.0,
        offerText: String,
        geohash: String? = null,
        validated: Boolean = true,
        offerActive: Boolean = true,
    ): SeedRestaurant {
        val (latitude, longitude) = Geo.offset(ORIGIN_LATITUDE, ORIGIN_LONGITUDE, northMeters, eastMeters)
        return SeedRestaurant(
            id = "partner-search-$slug-${UUID.randomUUID()}",
            name = name,
            latitude = latitude,
            longitude = longitude,
            geohash = geohash ?: Geo.geohashForLocation(latitude, longitude),
            offerText = offerText,
            validated = validated,
            offerActive = offerActive,
        )
    }

    private companion object {
        const val ORIGIN_LATITUDE = 45.75
        const val ORIGIN_LONGITUDE = 4.85
    }
}
