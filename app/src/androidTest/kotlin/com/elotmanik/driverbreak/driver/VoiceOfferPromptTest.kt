package com.elotmanik.driverbreak.driver

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.voice.OfferAnswer
import com.elotmanik.driverbreak.driver.voice.VoiceOffer
import com.elotmanik.driverbreak.driver.voice.VoiceOfferPrompt
import com.elotmanik.driverbreak.driver.voice.VoiceOfferTestTags
import com.elotmanik.driverbreak.driver.voice.VoiceOfferUiState
import com.elotmanik.driverbreak.driver.voice.VoiceOfferViewModel
import com.elotmanik.driverbreak.testing.FakeAnswerSound
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.FakeVoiceOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The real prompt, ViewModel and French resources, with fake voice output and
 * recognition (see TESTING.md). Real voice is checked on a phone.
 */
@RunWith(AndroidJUnit4::class)
class VoiceOfferPromptTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val offer = VoiceOffer(
        restaurantId = "r1",
        name = "Chez Marco",
        distanceMeters = 212,
        parkingInfo = "stationnement souvent disponible",
        offerText = "sandwich et boisson à 7 euros",
    )
    private val sound = FakeAnswerSound()
    private val results: MutableList<Pair<String, VoiceOffer>> = CopyOnWriteArrayList()

    private fun showPrompt(
        output: FakeVoiceOutput = FakeVoiceOutput(),
        input: FakeVoiceInput = FakeVoiceInput(),
        shownOffer: VoiceOffer = offer,
        timeoutMillis: Long = VoiceOfferViewModel.OFFER_TIMEOUT_MILLIS,
    ) {
        val viewModel = VoiceOfferViewModel(output, input, sound, offerTimeoutMillis = timeoutMillis)
        composeRule.setContent {
            DriverBreakTheme {
                VoiceOfferPrompt(
                    offer = shownOffer,
                    onAccepted = { results += "accepted" to it },
                    onDeclined = { results += "declined" to it },
                    onDismissed = { results += "dismissed" to it },
                    viewModel = viewModel,
                )
            }
        }
    }

    private fun waitForResult() {
        composeRule.waitUntil { results.isNotEmpty() }
        composeRule.waitForIdle()
    }

    private fun waitUntilListening(input: FakeVoiceInput) {
        composeRule.waitUntil { input.isListening }
    }

    @Test
    fun removingThePromptStopsTheVoiceWithoutAnAnswer() {
        val output = FakeVoiceOutput(holdSpeech = true)
        val viewModel = VoiceOfferViewModel(output, FakeVoiceInput(), sound)
        var shown by mutableStateOf(true)
        composeRule.setContent {
            DriverBreakTheme {
                if (shown) {
                    VoiceOfferPrompt(
                        offer = offer,
                        onAccepted = { results += "accepted" to it },
                        onDeclined = { results += "declined" to it },
                        onDismissed = { results += "dismissed" to it },
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.waitUntil { output.isSpeaking }

        shown = false

        composeRule.waitUntil { !output.isSpeaking }
        assertEquals(1, output.stopCount)
        assertEquals(VoiceOfferUiState.Hidden, viewModel.uiState.value)
        assertTrue(results.isEmpty())
    }

    @Test
    fun theOfferIsAnnouncedInFrenchInOneShortSentence() {
        val output = FakeVoiceOutput()
        showPrompt(output = output)

        composeRule.waitUntil { output.spoken.isNotEmpty() }

        assertEquals(
            listOf(
                "Chez Marco, à 200 mètres, stationnement souvent disponible, " +
                    "sandwich et boisson à 7 euros. Voulez-vous y aller ?",
            ),
            output.spoken,
        )
    }

    @Test
    fun aParkingPromiseIsAnnouncedWithHonestWording() {
        val output = FakeVoiceOutput()
        showPrompt(output = output, shownOffer = offer.copy(parkingInfo = "Place garantie devant !"))

        composeRule.waitUntil { output.spoken.isNotEmpty() }

        val announcement = output.spoken.single()
        assertTrue(announcement, announcement.contains("stationnement souvent disponible"))
        assertFalse(announcement, announcement.contains("garantie"))
    }

    @Test
    fun saying_oui_acceptsTheOfferWithASound() {
        val input = FakeVoiceInput()
        showPrompt(input = input)
        waitUntilListening(input)
        composeRule.onNodeWithTag(VoiceOfferTestTags.LISTENING).assertExists()

        input.hear("oui")
        waitForResult()

        assertEquals(listOf("accepted" to offer), results)
        assertEquals(listOf(OfferAnswer.ACCEPT), sound.played)
        composeRule.onNodeWithTag(VoiceOfferTestTags.PROMPT).assertDoesNotExist()
    }

    @Test
    fun saying_ouais_acceptsTheOffer() {
        val input = FakeVoiceInput()
        showPrompt(input = input)
        waitUntilListening(input)

        input.hear("Ouais vas-y")
        waitForResult()

        assertEquals(listOf("accepted" to offer), results)
    }

    @Test
    fun saying_nonMerci_declinesTheOfferWithASound() {
        val input = FakeVoiceInput()
        showPrompt(input = input)
        waitUntilListening(input)

        input.hear("Non merci")
        waitForResult()

        assertEquals(listOf("declined" to offer), results)
        assertEquals(listOf(OfferAnswer.DECLINE), sound.played)
    }

    @Test
    fun theAcceptButtonWorksDuringTheAnnouncementAndStopsTheVoice() {
        val output = FakeVoiceOutput(holdSpeech = true)
        val input = FakeVoiceInput()
        showPrompt(output = output, input = input)
        composeRule.waitUntil { output.isSpeaking }

        composeRule.onNodeWithTag(VoiceOfferTestTags.ACCEPT).performClick()
        waitForResult()

        assertEquals(listOf("accepted" to offer), results)
        assertEquals(1, output.stopCount)
        assertEquals(0, input.listenCount)
        assertEquals(listOf(OfferAnswer.ACCEPT), sound.played)
    }

    @Test
    fun theDeclineButtonWinsOverALaterVoiceAnswer() {
        val input = FakeVoiceInput()
        showPrompt(input = input)
        waitUntilListening(input)

        composeRule.onNodeWithTag(VoiceOfferTestTags.DECLINE).performClick()
        input.hear("oui")
        waitForResult()

        assertEquals(listOf("declined" to offer), results)
        assertEquals(listOf(OfferAnswer.DECLINE), sound.played)
        assertEquals(1, input.cancelCount)
    }

    @Test
    fun theButtonsWorkWithoutTheMicrophone() {
        val input = FakeVoiceInput(microphoneGranted = false)
        showPrompt(input = input)
        composeRule.onNodeWithTag(VoiceOfferTestTags.ACCEPT).assertExists()

        composeRule.onNodeWithTag(VoiceOfferTestTags.ACCEPT).performClick()
        waitForResult()

        assertEquals(listOf("accepted" to offer), results)
        assertEquals(0, input.listenCount)
    }

    @Test
    fun withoutAnAnswerTheOfferDismissesItself() {
        val input = FakeVoiceInput()
        showPrompt(input = input, timeoutMillis = SHORT_TIMEOUT_MILLIS)

        waitForResult()

        assertEquals(listOf("dismissed" to offer), results)
        assertTrue(sound.played.isEmpty())
        composeRule.onNodeWithTag(VoiceOfferTestTags.PROMPT).assertDoesNotExist()
    }

    @Test
    fun theTickSitsAboveTheCrossAndBothAreLargeEnoughToTap() {
        showPrompt(output = FakeVoiceOutput(holdSpeech = true))
        composeRule.waitUntil {
            composeRule.onAllNodesWithTag(VoiceOfferTestTags.ACCEPT).fetchSemanticsNodes().isNotEmpty()
        }

        val accept = composeRule.onNodeWithTag(VoiceOfferTestTags.ACCEPT)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        val decline = composeRule.onNodeWithTag(VoiceOfferTestTags.DECLINE)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        assertTrue(accept.getUnclippedBoundsInRoot().bottom <= decline.getUnclippedBoundsInRoot().top)
        composeRule.onNodeWithTag(VoiceOfferTestTags.NAME).assertExists()
    }

    private companion object {
        /** Short, so the test waits for the dismissal instead of a fixed delay. */
        const val SHORT_TIMEOUT_MILLIS = 500L
    }
}
