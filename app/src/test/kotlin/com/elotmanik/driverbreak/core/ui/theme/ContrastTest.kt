package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * WCAG 2.x contrast of the token pairs in #82, from relative luminance. Thresholds: 4.5:1 for
 * text (AA), 7:1 (AAA) where #82 asks for it, 3:1 for non-text. docs/THEME.md lists the ratios;
 * running this test prints them again.
 */
class ContrastTest {

    @Test
    fun lightPairsMeetTheirLevel() {
        assertPairs(
            "light",
            listOf(
                Pair("primary / onPrimary", LightTokens.Primary to LightTokens.OnPrimary) to AAA,
                Pair("primaryContainer / onPrimaryContainer", LightTokens.PrimaryContainer to LightTokens.OnPrimaryContainer) to AAA,
                Pair("secondary / onSecondary", LightTokens.Secondary to LightTokens.OnSecondary) to AA,
                Pair("secondaryContainer / onSecondaryContainer", LightTokens.SecondaryContainer to LightTokens.OnSecondaryContainer) to AAA,
                Pair("tertiary / onTertiary", LightTokens.Tertiary to LightTokens.OnTertiary) to AA,
                Pair("tertiaryContainer / onTertiaryContainer", LightTokens.TertiaryContainer to LightTokens.OnTertiaryContainer) to AAA,
                Pair("error / onError", LightTokens.Error to LightTokens.OnError) to AA,
                Pair("errorContainer / onErrorContainer", LightTokens.ErrorContainer to LightTokens.OnErrorContainer) to AAA,
                Pair("surface / onSurface", LightTokens.Surface to LightTokens.OnSurface) to 15.0,
                Pair("background / onBackground", LightTokens.Background to LightTokens.OnBackground) to 15.0,
                Pair("surface / onSurfaceVariant", LightTokens.Surface to LightTokens.OnSurfaceVariant) to AAA,
                Pair("surface / outline (non-text)", LightTokens.Surface to LightTokens.Outline) to 5.0,
                Pair("surface / primary (brand icon)", LightTokens.Surface to LightTokens.Primary) to AAA,
            ),
        )
    }

    @Test
    fun darkPairsMeetTheirLevel() {
        assertPairs(
            "dark",
            listOf(
                Pair("primary / onPrimary", DarkTokens.Primary to DarkTokens.OnPrimary) to AAA,
                Pair("surface / primary (brand icon)", DarkTokens.Surface to DarkTokens.Primary) to AAA,
                Pair("primaryContainer / onPrimaryContainer", DarkTokens.PrimaryContainer to DarkTokens.OnPrimaryContainer) to AAA,
                Pair("secondary / onSecondary", DarkTokens.Secondary to DarkTokens.OnSecondary) to AAA,
                Pair("secondaryContainer / onSecondaryContainer", DarkTokens.SecondaryContainer to DarkTokens.OnSecondaryContainer) to AAA,
                Pair("tertiary / onTertiary", DarkTokens.Tertiary to DarkTokens.OnTertiary) to AAA,
                Pair("tertiaryContainer / onTertiaryContainer", DarkTokens.TertiaryContainer to DarkTokens.OnTertiaryContainer) to AAA,
                Pair("error / onError", DarkTokens.Error to DarkTokens.OnError) to AAA,
                Pair("errorContainer / onErrorContainer", DarkTokens.ErrorContainer to DarkTokens.OnErrorContainer) to AAA,
                Pair("surface / onSurface", DarkTokens.Surface to DarkTokens.OnSurface) to 14.0,
                Pair("surface / onSurfaceVariant", DarkTokens.Surface to DarkTokens.OnSurfaceVariant) to AAA,
                Pair("surface / outline (non-text)", DarkTokens.Surface to DarkTokens.Outline) to 5.0,
            ),
        )
    }

    @Test
    fun acceptAndDeclineAreReadableAndTheirEdgeStandsOutOnBothBackgrounds() {
        assertPairs(
            "actions",
            listOf(
                Pair("accept / onAccept", ActionTokens.Accept to ActionTokens.OnAccept) to AA,
                Pair("decline / onDecline", ActionTokens.Decline to ActionTokens.OnDecline) to AAA,
                Pair("cream / decline border", LightTokens.Background to ActionTokens.DeclineBorder) to AAA,
                Pair("asphalt / accept ring", DarkTokens.Background to ActionTokens.AcceptRing) to NON_TEXT,
                Pair("cream / accept", LightTokens.Background to ActionTokens.Accept) to NON_TEXT,
                Pair("asphalt / decline", DarkTokens.Background to ActionTokens.Decline) to NON_TEXT,
                Pair("disc / onDisc", OverlayTokens.Disc to OverlayTokens.OnDisc) to AAA,
                Pair("details / onDetails (over white)", OverlayTokens.DetailsBackground.compositeOver(Color.White) to OverlayTokens.OnDetails) to AAA,
            ),
        )
        // Why the edges are mandatory: without them, these fall under WCAG 1.4.11.
        assertTrue(ratio(DarkTokens.Background, ActionTokens.Accept) < NON_TEXT)
        assertTrue(ratio(LightTokens.Background, ActionTokens.Decline) < NON_TEXT)
    }

    private fun assertPairs(scheme: String, pairs: List<Pair<Pair<String, Pair<Color, Color>>, Double>>) {
        pairs.forEach { (pair, minimum) ->
            val (name, colors) = pair
            val value = ratio(colors.first, colors.second)
            println("$scheme  $name  %.2f:1  (min %.1f)".format(value, minimum))
            assertTrue("$scheme $name is %.2f:1, under %.1f".format(value, minimum), value >= minimum)
        }
    }

    companion object {
        const val AA = 4.5
        const val AAA = 7.0
        const val NON_TEXT = 3.0

        fun ratio(first: Color, second: Color): Double {
            val lighter = maxOf(luminance(first), luminance(second))
            val darker = minOf(luminance(first), luminance(second))
            return (lighter + 0.05) / (darker + 0.05)
        }

        /** WCAG 2.x relative luminance, from the sRGB channels. */
        private fun luminance(color: Color): Double {
            fun channel(value: Float): Double {
                val c = value.toDouble()
                return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        }
    }
}
