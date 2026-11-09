package com.elotmanik.driverbreak.merchant

import android.Manifest
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardTestTags
import com.elotmanik.driverbreak.merchant.scan.MerchantScanTestTags
import com.elotmanik.driverbreak.merchant.scan.ScanCodeInjector
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.SeedRestaurant
import com.elotmanik.driverbreak.testing.revokeRuntimePermission
import com.elotmanik.driverbreak.testing.waitForTag
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * The merchant scan screen against the Firebase emulators. The camera is left
 * off: an emulator scene can contain its own QR code, and there is no driver
 * code in front of the lens. The debug injector delivers the token the camera
 * would have read. The Cloud Function still verifies it and writes the visit.
 * The restaurant is seeded because merchant sign-up (#9) is not on this branch.
 */
@RunWith(AndroidJUnit4::class)
class MerchantScanFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var merchantUid: String
    private var restaurantId: String = ""
    private var driverUid: String = ""

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        merchantUid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(merchantUid, UserRole.MERCHANT)
        restaurantId = "resto-${UUID.randomUUID()}"
        driverUid = "driver-${UUID.randomUUID()}"
        revokeRuntimePermission(Manifest.permission.CAMERA)
    }

    @After
    fun tearDown() {
        if (restaurantId.isNotEmpty()) {
            EmulatorFirestoreAdmin.listVisits()
                .filter { it.restaurantId == restaurantId }
                .forEach { EmulatorFirestoreAdmin.deleteVisit(it.id) }
            EmulatorFirestoreAdmin.deleteRestaurant(restaurantId)
        }
        if (driverUid.isNotEmpty()) EmulatorFirestoreAdmin.deleteUser(driverUid)
        EmulatorTestSupport.signOut()
    }

    @Test
    fun scanningTheDriversCodeRecordsTheVisit() {
        val token = token()
        seedRestaurant()
        EmulatorFirestoreAdmin.createUser(driverUid, UserRole.DRIVER.firestoreValue, token)

        ActivityScenario.launch(MainActivity::class.java).use {
            openScan()
            submit(token)

            composeRule.waitForTag(MerchantScanTestTags.RECORDED)
            val visit = visitsForRestaurant().single()
            assertEquals(driverUid, visit.driverUid)
            assertEquals(restaurantId, visit.restaurantId)
            assertEquals(merchantUid, visit.scannedByUid)
            assertTrue(visit.hasScannedAt)

            composeRule.onNodeWithTag(CommonTestTags.BACK).performScrollTo().performClick()
            composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
                composeRule.onAllNodesWithText("1 visite").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    @Test
    fun anUnknownCodeDoesNotRecordAVisit() {
        seedRestaurant()
        EmulatorFirestoreAdmin.createUser(driverUid, UserRole.DRIVER.firestoreValue, token())

        ActivityScenario.launch(MainActivity::class.java).use {
            openScan()
            submit(token())

            composeRule.waitForTag(CommonTestTags.ERROR_MESSAGE)
            val message = InstrumentationRegistry.getInstrumentation()
                .targetContext
                .getString(R.string.error_qr_not_found)
            composeRule.onNodeWithTag(CommonTestTags.ERROR_MESSAGE).assertTextEquals(message)
            assertTrue(visitsForRestaurant().isEmpty())
        }
    }

    @Test
    fun aCodeThatIsNotADriverBreakCodeDoesNotRecordAVisit() {
        seedRestaurant()

        ActivityScenario.launch(MainActivity::class.java).use {
            openScan()
            submit("not-a-driver-break-code")

            composeRule.waitForTag(CommonTestTags.ERROR_MESSAGE)
            val message = InstrumentationRegistry.getInstrumentation()
                .targetContext
                .getString(R.string.error_qr_invalid)
            composeRule.onNodeWithTag(CommonTestTags.ERROR_MESSAGE).assertTextEquals(message)
            assertTrue(visitsForRestaurant().isEmpty())
        }
    }

    private fun submit(raw: String) {
        EmulatorTestSupport.waitFor("scan screen listening") { ScanCodeInjector.submit(raw) }
    }

    private fun openScan() {
        val button = MerchantDashboardTestTags.scan(restaurantId)
        composeRule.waitForTag(button)
        composeRule.onNodeWithTag(button).performScrollTo().performClick()
        composeRule.waitForTag(MerchantScanTestTags.ALLOW_CAMERA)
    }

    private fun visitsForRestaurant() =
        EmulatorFirestoreAdmin.listVisits().filter { it.restaurantId == restaurantId }

    private fun seedRestaurant() {
        EmulatorFirestoreAdmin.createRestaurant(
            SeedRestaurant(
                id = restaurantId,
                name = "Chez Marco",
                latitude = 48.8566,
                longitude = 2.3522,
                geohash = "u09tvw0f",
                offerText = "café offert",
                validated = true,
                ownerUid = merchantUid,
            ),
        )
    }

    /** 43 characters, the shape issueQrToken returns. */
    private fun token(): String =
        (UUID.randomUUID().toString().replace("-", "") + "AAAAAAAAAAA").take(43)
}
