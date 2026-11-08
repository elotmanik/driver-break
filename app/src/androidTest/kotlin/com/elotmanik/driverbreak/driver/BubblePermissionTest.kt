package com.elotmanik.driverbreak.driver

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.SettingsOverlayPermission
import com.elotmanik.driverbreak.driver.home.DriverHomeScreen
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.search.PartnerMatch
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.OverlayPermissionShell
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The overlay grant is a system screen, which Compose UI tests cannot drive. */
@RunWith(AndroidJUnit4::class)
class BubblePermissionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Before
    fun denyDrawingOverOtherApps() {
        OverlayPermissionShell.setAllowed(false)
    }

    @After
    fun leaveTheSystemScreen() {
        device.pressBack()
        OverlayPermissionShell.setAllowed(false)
    }

    @Test
    fun requestingOverlayPermissionOpensTheSystemScreen() {
        val viewModel = DriverHomeViewModel(
            locationTracker = object : LocationTracker {
                override fun hasPermission(): Boolean = true
                override fun updates(): Flow<LocationUpdate> = emptyFlow()
            },
            partnerSearchRepository = object : PartnerSearchRepository {
                override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> =
                    Outcome.Success(null)
            },
            voiceInput = FakeVoiceInput(microphoneGranted = true),
            overlayPermission = SettingsOverlayPermission(context),
            bubbleOverlay = BubbleOverlay.NONE,
        )
        composeRule.setContent {
            DriverBreakTheme {
                DriverHomeScreen(onShowQr = {}, onSignOut = {}, viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
        composeRule.onNodeWithTag(DriverHomeTestTags.OVERLAY_PERMISSION).performScrollTo().performClick()

        val opened = device.wait({ it.currentPackageName != context.packageName }, 8_000)
        assertTrue(opened == true)
    }
}
