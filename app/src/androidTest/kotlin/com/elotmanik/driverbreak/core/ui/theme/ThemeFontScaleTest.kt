package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.driver.voice.VoiceOffer
import com.elotmanik.driverbreak.driver.voice.VoiceOfferContent
import com.elotmanik.driverbreak.driver.voice.VoiceOfferTestTags
import com.elotmanik.driverbreak.driver.voice.VoiceOfferUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Text follows the driver's font size at ×1.3 and ×2.0 (#82): no Material 3 style is cut or shrinks,
 * and the offer's ✓ and ✗ grow with their mark instead of cutting it.
 */
@RunWith(AndroidJUnit4::class)
class ThemeFontScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var fontScale by mutableFloatStateOf(1f)

    @Test
    fun everyStyleGrowsAtOnePointThree() = assertStylesGrow(1.3f)

    @Test
    fun everyStyleGrowsAtTwo() = assertStylesGrow(2f)

    @Test
    fun theOfferButtonsKeepTheirMarkAtOnePointThree() = assertOfferButtonsFit(1.3f)

    @Test
    fun theOfferButtonsKeepTheirMarkAtTwo() = assertOfferButtonsFit(2f)

    private fun assertStylesGrow(scale: Float) {
        val styles = styles()
        show {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                styles.forEach { (name, style) -> Text("Aa", style = style, modifier = Modifier.testTag(name)) }
            }
        }
        val before = styles.keys.associateWith { lineHeight(it) }

        fontScale = scale
        composeRule.waitForIdle()

        styles.keys.forEach { name ->
            val layout = textLayout(composeRule.onNodeWithTag(name))
            assertFalse("$name is cut at ×$scale: ${describe(layout)}", isCut(layout))
            val grown = layout.multiParagraph.getLineHeight(0)
            val base = before.getValue(name)
            assertEquals("$name font scale", scale, layout.layoutInput.density.fontScale, 0.001f)
            // From API 34 Android enlarges large text less than small text (non-linear font
            // scaling), so a display style may barely grow at ×1.3. It never shrinks, and body
            // and label text grows at least half as much as the scale asks.
            assertTrue("$name shrank at ×$scale: $base to $grown", grown >= base)
            if (styles.getValue(name).fontSize.value <= 16f) {
                assertTrue("$name at ×$scale: $base to $grown", grown >= base * (1 + (scale - 1) / 2))
            }
        }
    }

    private fun assertOfferButtonsFit(scale: Float) {
        fontScale = scale
        show {
            VoiceOfferContent(
                state = VoiceOfferUiState.Showing(OFFER, listening = false),
                onAccept = {},
                onDecline = {},
            )
        }

        listOf(
            VoiceOfferTestTags.ACCEPT to VoiceOfferTestTags.ACCEPT_MARK,
            VoiceOfferTestTags.DECLINE to VoiceOfferTestTags.DECLINE_MARK,
        ).forEach { (buttonTag, markTag) ->
            val button = bounds(composeRule.onNodeWithTag(buttonTag))
            val markNode = composeRule.onNodeWithTag(markTag, useUnmergedTree = true)
            val mark = bounds(markNode)
            val markLayout = textLayout(markNode)
            assertFalse("$markTag is cut at ×$scale: ${describe(markLayout)}", isCut(markLayout))
            assertTrue("$markTag $mark is outside $buttonTag $button at ×$scale", button.contains(mark))
            assertEquals("$buttonTag is not square at ×$scale", button.width, button.height, 1f)
            with(composeRule.density) { assertTrue("$buttonTag at ×$scale", button.width >= 72.dp.toPx() - 1f) }
        }
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                DriverBreakTheme(darkTheme = false) { content() }
            }
        }
    }

    private fun styles(): Map<String, TextStyle> = with(DriverBreakTypography) {
        mapOf(
            "displayLarge" to displayLarge, "displayMedium" to displayMedium, "displaySmall" to displaySmall,
            "headlineLarge" to headlineLarge, "headlineMedium" to headlineMedium, "headlineSmall" to headlineSmall,
            "titleLarge" to titleLarge, "titleMedium" to titleMedium, "titleSmall" to titleSmall,
            "bodyLarge" to bodyLarge, "bodyMedium" to bodyMedium, "bodySmall" to bodySmall,
            "labelLarge" to labelLarge, "labelMedium" to labelMedium, "labelSmall" to labelSmall,
        )
    }

    private fun lineHeight(tag: String) = textLayout(composeRule.onNodeWithTag(tag)).multiParagraph.getLineHeight(0)

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    /**
     * Lines or height cut, or a line wider than the text's box. Not hasVisualOverflow: it compares
     * the box with the paragraph's width, which is the whole constraint, wider than a short text.
     */
    private fun isCut(layout: TextLayoutResult): Boolean {
        val paragraph = layout.multiParagraph
        val widest = (0 until paragraph.lineCount).maxOf { paragraph.getLineWidth(it) }
        return paragraph.didExceedMaxLines || layout.size.height < paragraph.height || layout.size.width + 1 < widest
    }

    private fun describe(layout: TextLayoutResult) =
        "size ${layout.size}, paragraph ${layout.multiParagraph.width}x${layout.multiParagraph.height}, " +
            "maxLines exceeded ${layout.multiParagraph.didExceedMaxLines}, constraints ${layout.layoutInput.constraints}"

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun Rect.contains(other: Rect) =
        other.left >= left - 1f && other.top >= top - 1f && other.right <= right + 1f && other.bottom <= bottom + 1f

    private companion object {
        val OFFER = VoiceOffer("r1", "Chez Marco", 200, "stationnement souvent disponible", "sandwich et boisson à 7 euros")
    }
}
