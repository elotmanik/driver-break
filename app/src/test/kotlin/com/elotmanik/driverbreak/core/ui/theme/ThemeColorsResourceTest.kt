package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Color.kt (Compose) and colors.xml (XML theme, bubble, notification) hold the same values, so
 * the offer screen and the bubble can no longer drift apart (#82). The bubble reads its colors
 * from these resources; ThemeResourcesTest checks the same values once compiled, on a device.
 */
class ThemeColorsResourceTest {

    private val day = colors(File("src/main/res/values/colors.xml"))
    private val night = colors(File("src/main/res/values-night/colors.xml"))
    private val dimens = dimens(File("src/main/res/values/dimens.xml"))

    @Test
    fun theLightSchemeMatchesTheDayResources() {
        assertSameColors("theme_", ThemeTokenFields.colors(LightTokens), day)
    }

    @Test
    fun theDarkSchemeMatchesTheNightResources() {
        assertSameColors("theme_", ThemeTokenFields.colors(DarkTokens), night)
    }

    @Test
    fun acceptAndDeclineMatchTheResourcesAndAreNeverOverriddenAtNight() {
        assertSameColors("action_", ThemeTokenFields.colors(ActionTokens), day)
        assertTrue("night overrides ${night.keys}", night.keys.all { it.startsWith("theme_") })
    }

    @Test
    fun theOverlayTokensMatchTheResourcesAndIgnoreTheTheme() {
        assertSameColors("overlay_", ThemeTokenFields.colors(OverlayTokens), day)
        assertEquals(argb(BrandPetrol), day.getValue("overlay_disc"))
        assertEquals(argb(BrandPetrol), day.getValue("brand_petrol"))
    }

    @Test
    fun theRingBorderAndShadowWidthsMatchTheDimens() {
        val expected = ThemeTokenFields.dps(ActionTokens).mapKeys { "action_" + ThemeTokenFields.resourceName(it.key) } +
            ThemeTokenFields.dps(OverlayTokens).mapKeys { "overlay_" + ThemeTokenFields.resourceName(it.key) }
        assertEquals(
            mapOf(
                "action_accept_ring_width" to 2f,
                "action_decline_border_width" to 2f,
                "overlay_disc_ring_width" to 2f,
                "overlay_disc_shadow" to 6f,
            ),
            expected.mapValues { it.value.value },
        )
        expected.forEach { (name, dp) -> assertEquals(name, "${dp.value.toInt()}dp", dimens[name]) }
    }

    @Test
    fun theOldDivergentGreensAndRedsAreGone() {
        val values = day.values + night.values
        listOf(0xFF1B7F3B, 0xFF1B8A3A, 0xFFB3261E, 0xFFC62828).forEach { old ->
            assertTrue("#%08X is still used".format(old), old.toInt() !in values)
        }
        assertEquals(0xFF146C2E.toInt(), day.getValue("action_accept"))
        assertEquals(0xFFFFDAD6.toInt(), day.getValue("action_decline"))
        assertEquals(0xFF8C0009.toInt(), day.getValue("action_decline_border"))
    }

    private fun assertSameColors(prefix: String, tokens: Map<String, androidx.compose.ui.graphics.Color>, resources: Map<String, Int>) {
        val expected = tokens.entries.associate { (name, color) -> prefix + ThemeTokenFields.resourceName(name) to argb(color) }
        val actual = resources.filterKeys { it.startsWith(prefix) }
        assertTrue("no $prefix tokens", expected.isNotEmpty())
        assertEquals(expected.toSortedMap().mapValues { hex(it.value) }, actual.toSortedMap().mapValues { hex(it.value) })
    }

    private fun argb(color: androidx.compose.ui.graphics.Color) = color.toArgb()

    private fun hex(value: Int) = "#%08X".format(value)

    private fun colors(file: File): Map<String, Int> = elements(file, "color").mapValues { (_, value) ->
        check(value.matches(Regex("#[0-9A-Fa-f]{8}"))) { "$value in $file is not #AARRGGBB" }
        value.removePrefix("#").toLong(16).toInt()
    }

    private fun dimens(file: File): Map<String, String> = elements(file, "dimen")

    private fun elements(file: File, tag: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName(tag)
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            node.attributes.getNamedItem("name").nodeValue to node.textContent.trim()
        }
    }
}
