package com.elotmanik.driverbreak.core.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.google.android.material.R as MaterialR

/**
 * The compiled resources, which the bubble and the notification read, hold the Compose tokens,
 * in the day and the night configuration (#82). The XML theme is Material 3 DayNight, and the
 * Compose theme never takes dynamic colors.
 */
@RunWith(AndroidJUnit4::class)
class ThemeResourcesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = configured(Configuration.UI_MODE_NIGHT_NO)
    private val night = configured(Configuration.UI_MODE_NIGHT_YES)

    @Test
    fun theDayResourcesHoldTheLightTokens() {
        assertResources(day, "theme_", ThemeTokenFields.colors(LightTokens))
    }

    @Test
    fun theNightResourcesHoldTheDarkTokens() {
        assertResources(night, "theme_", ThemeTokenFields.colors(DarkTokens))
    }

    @Test
    fun theBubbleAndTheOfferScreenShareAcceptAndDeclineDayAndNight() {
        listOf(day, night).forEach { configured ->
            assertResources(configured, "action_", ThemeTokenFields.colors(ActionTokens))
            assertResources(configured, "overlay_", ThemeTokenFields.colors(OverlayTokens))
            assertEquals(BrandPetrol.toArgb(), configured.getColor(R.color.brand_petrol))
        }
        val density = context.resources.displayMetrics.density
        listOf(
            R.dimen.action_accept_ring_width to ActionTokens.AcceptRingWidth,
            R.dimen.action_decline_border_width to ActionTokens.DeclineBorderWidth,
            R.dimen.overlay_disc_ring_width to OverlayTokens.DiscRingWidth,
            R.dimen.overlay_disc_shadow to OverlayTokens.DiscShadow,
        ).forEach { (id, dp) ->
            assertEquals(context.resources.getResourceEntryName(id), dp.value * density, context.resources.getDimension(id), 0.01f)
        }
    }

    @Test
    fun theXmlThemeIsMaterial3DayNightWithTheBrandColors() {
        val dayTheme = ContextThemeWrapper(day, R.style.Theme_DriverBreak)
        val nightTheme = ContextThemeWrapper(night, R.style.Theme_DriverBreak)

        assertTrue(boolean(dayTheme, MaterialR.attr.isMaterial3Theme))
        assertTrue(boolean(dayTheme, androidx.appcompat.R.attr.isLightTheme))
        assertFalse(boolean(nightTheme, androidx.appcompat.R.attr.isLightTheme))
        assertEquals(LightTokens.Primary.toArgb(), color(dayTheme, androidx.appcompat.R.attr.colorPrimary))
        assertEquals(LightTokens.Background.toArgb(), color(dayTheme, android.R.attr.colorBackground))
        assertEquals(LightTokens.Tertiary.toArgb(), color(dayTheme, MaterialR.attr.colorTertiary))
        assertEquals(DarkTokens.Primary.toArgb(), color(nightTheme, androidx.appcompat.R.attr.colorPrimary))
        assertEquals(DarkTokens.Background.toArgb(), color(nightTheme, android.R.attr.colorBackground))
        assertEquals(DarkTokens.Tertiary.toArgb(), color(nightTheme, MaterialR.attr.colorTertiary))
    }

    @Test
    fun theComposeThemeIgnoresDynamicColor() {
        var light: ColorScheme? = null
        var dark: ColorScheme? = null
        composeRule.setContent {
            DriverBreakTheme(darkTheme = false) { light = MaterialTheme.colorScheme }
            DriverBreakTheme(darkTheme = true) { dark = MaterialTheme.colorScheme }
        }
        composeRule.waitForIdle()

        // From API 31 a dynamic scheme would take the wallpaper's colors instead.
        assertEquals(BrandPetrol, light?.primary)
        assertEquals(LightTokens.Background, light?.background)
        assertEquals(DarkTokens.Primary, dark?.primary)
        assertEquals(DarkTokens.Background, dark?.background)
    }

    @Test
    fun textWithoutAColorReadsOnTheAppBackgroundDayAndNight() {
        var dayText: Color? = null
        var nightText: Color? = null
        composeRule.setContent {
            Column {
                DriverBreakApp(darkTheme = false) { dayText = LocalContentColor.current }
                DriverBreakApp(darkTheme = true) { nightText = LocalContentColor.current }
            }
        }
        composeRule.waitForIdle()

        assertEquals(LightTokens.OnBackground, dayText)
        assertEquals(DarkTokens.OnBackground, nightText)
    }

    private fun assertResources(configured: Context, prefix: String, tokens: Map<String, Color>) {
        assertTrue("no $prefix tokens", tokens.isNotEmpty())
        tokens.forEach { (field, token) ->
            val name = prefix + ThemeTokenFields.resourceName(field)
            val id = configured.resources.getIdentifier(name, "color", context.packageName)
            assertNotEquals("no color resource $name", 0, id)
            assertEquals(name, hex(token.toArgb()), hex(configured.getColor(id)))
        }
    }

    private fun configured(nightMode: Int): Context {
        val configuration = Configuration(context.resources.configuration)
        configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        return context.createConfigurationContext(configuration)
    }

    private fun color(themed: Context, attr: Int): Int {
        val value = TypedValue()
        check(themed.theme.resolveAttribute(attr, value, true)) { "attribute $attr is not set" }
        return value.data
    }

    private fun boolean(themed: Context, attr: Int): Boolean {
        val value = TypedValue()
        return themed.theme.resolveAttribute(attr, value, true) && value.data != 0
    }

    private fun hex(value: Int) = "#%08X".format(value)
}
