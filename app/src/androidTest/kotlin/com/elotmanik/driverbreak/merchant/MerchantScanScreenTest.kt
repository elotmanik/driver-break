package com.elotmanik.driverbreak.merchant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.merchant.scan.MerchantScanContent
import com.elotmanik.driverbreak.merchant.scan.MerchantScanTestTags
import com.elotmanik.driverbreak.merchant.scan.MerchantScanUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The scan screen's states, with no camera and no Firebase. */
@RunWith(AndroidJUnit4::class)
class MerchantScanScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun asksForTheCameraBeforeShowingThePreview() {
        show(MerchantScanUiState.Scanning, cameraGranted = false)

        composeRule.onNodeWithText(text(R.string.merchant_scan_permission)).assertIsDisplayed()
        composeRule.onNodeWithTag(MerchantScanTestTags.ALLOW_CAMERA).performScrollTo().performClick()

        assertEquals(listOf("allow"), events)
        assertEquals(0, composeRule.onAllNodesWithTag(MerchantScanTestTags.CAMERA).fetchSemanticsNodes().size)
    }

    @Test
    fun aDeniedCameraOffersTheSettingsScreen() {
        show(MerchantScanUiState.Scanning, cameraGranted = false, showSettings = true)

        composeRule.onNodeWithTag(MerchantScanTestTags.OPEN_SETTINGS).performScrollTo().performClick()

        assertEquals(listOf("settings"), events)
    }

    @Test
    fun scanningShowsTheHintAndTheCamera() {
        show(MerchantScanUiState.Scanning, cameraGranted = true)

        composeRule.onNodeWithTag(MerchantScanTestTags.HINT).assertIsDisplayed()
        composeRule.onNodeWithTag(MerchantScanTestTags.CAMERA).assertIsDisplayed()
    }

    @Test
    fun aRecordedVisitOffersAnotherScan() {
        show(MerchantScanUiState.Recorded, cameraGranted = true)

        composeRule.onNodeWithTag(MerchantScanTestTags.RECORDED).assertIsDisplayed()
        composeRule.onNodeWithTag(MerchantScanTestTags.SCAN_ANOTHER).performScrollTo().performClick()

        assertEquals(listOf("again"), events)
    }

    @Test
    fun aCameraFailureOffersARetry() {
        show(MerchantScanUiState.Scanning, cameraGranted = true, cameraUnavailable = true)

        composeRule.onNodeWithText(text(R.string.merchant_scan_camera_unavailable)).assertIsDisplayed()
        composeRule.onNodeWithTag(MerchantScanTestTags.CAMERA_RETRY).performScrollTo().performClick()

        assertEquals(listOf("camera"), events)
    }

    @Test
    fun aRejectedCodeSaysWhatToDoNext() {
        show(MerchantScanUiState.Failed(R.string.error_qr_not_found), cameraGranted = true)

        composeRule.onNodeWithTag(CommonTestTags.ERROR_MESSAGE).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.error_qr_not_found)).assertIsDisplayed()
        composeRule.onNodeWithTag(MerchantScanTestTags.SCAN_RETRY).performScrollTo().performClick()

        assertEquals(listOf("again"), events)
    }

    private fun show(
        state: MerchantScanUiState,
        cameraGranted: Boolean,
        showSettings: Boolean = false,
        cameraUnavailable: Boolean = false,
    ) {
        events.clear()
        composeRule.setContent {
            DriverBreakTheme {
                MerchantScanContent(
                    state = state,
                    cameraGranted = cameraGranted,
                    showSettings = showSettings,
                    cameraUnavailable = cameraUnavailable,
                    onAllowCamera = { events += "allow" },
                    onOpenSettings = { events += "settings" },
                    onScanAgain = { events += "again" },
                    onRetryCamera = { events += "camera" },
                    onBack = {},
                    onSignOut = {},
                    camera = {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag(MerchantScanTestTags.CAMERA),
                        )
                    },
                )
            }
        }
    }

    private fun text(id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
