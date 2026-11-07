package com.elotmanik.driverbreak.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.account.qr.DriverQrContent
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.account.qr.DriverQrUiState
import com.elotmanik.driverbreak.account.qr.QrCodeContent
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The QR code on screen encodes exactly the token in the UI state. No Firebase needed. */
@RunWith(AndroidJUnit4::class)
class DriverQrContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displayedCodeHoldsTheTokenAndFollowsItsChanges() {
        var state by mutableStateOf<DriverQrUiState>(DriverQrUiState.Ready(FIRST_TOKEN))
        composeRule.setContent {
            DriverBreakTheme {
                DriverQrContent(state = state, onRegenerate = {}, onRetry = {}, onBack = {}, onSignOut = {})
            }
        }

        assertEquals(FIRST_TOKEN, displayedToken())

        state = DriverQrUiState.Ready(SECOND_TOKEN)
        composeRule.waitForIdle()
        assertEquals(SECOND_TOKEN, displayedToken())
    }

    private fun displayedToken(): String =
        composeRule.onNodeWithTag(DriverQrTestTags.QR_CODE).fetchSemanticsNode().config[QrCodeContent]

    private companion object {
        const val FIRST_TOKEN = "first-token-first-token-first-token-firstx"
        const val SECOND_TOKEN = "second-token-second-token-second-token-sec"
    }
}
