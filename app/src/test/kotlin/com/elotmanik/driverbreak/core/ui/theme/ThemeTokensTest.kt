package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTokensTest {

    @Test
    fun theSchemesUseThePetrolBrandAndNotTheDefaultViolet() {
        val violet = lightColorScheme()
        assertEquals(BrandPetrol, LightColorScheme.primary)
        assertEquals(BrandPetrol, DarkColorScheme.primaryContainer)
        listOf(
            LightColorScheme.primary to violet.primary,
            LightColorScheme.primaryContainer to violet.primaryContainer,
            LightColorScheme.secondaryContainer to violet.secondaryContainer,
            LightColorScheme.surface to violet.surface,
            LightColorScheme.surfaceVariant to violet.surfaceVariant,
            LightColorScheme.surfaceContainer to violet.surfaceContainer,
            LightColorScheme.surfaceContainerHigh to violet.surfaceContainerHigh,
            LightColorScheme.outlineVariant to violet.outlineVariant,
            LightColorScheme.inversePrimary to violet.inversePrimary,
        ).forEach { (ours, default) -> assertNotEquals(default, ours) }
        assertEquals(LightTokens.Background, LightColorScheme.background)
        assertEquals(DarkTokens.Background, DarkColorScheme.background)
    }

    @Test
    fun everyStyleIsRobotoInSp() {
        val styles = styles(DriverBreakTypography)
        assertEquals(15, styles.size)
        styles.forEach { (name, style) ->
            assertEquals(name, Roboto, style.fontFamily)
            assertTrue("$name size ${style.fontSize}", style.fontSize.isSp)
            assertTrue("$name line height ${style.lineHeight}", style.lineHeight.isSp)
            assertTrue("$name line height is under its size", style.lineHeight.value >= style.fontSize.value)
        }
    }

    @Test
    fun theSizesFollowTheMaterial3Scale() {
        val baseline = styles(Typography())
        styles(DriverBreakTypography).forEach { (name, style) ->
            val default = baseline.getValue(name)
            assertEquals(name, default.fontSize, style.fontSize)
            assertEquals(name, default.lineHeight, style.lineHeight)
            assertEquals(name, default.fontWeight, style.fontWeight)
        }
    }

    private fun styles(typography: Typography): Map<String, TextStyle> = mapOf(
        "displayLarge" to typography.displayLarge,
        "displayMedium" to typography.displayMedium,
        "displaySmall" to typography.displaySmall,
        "headlineLarge" to typography.headlineLarge,
        "headlineMedium" to typography.headlineMedium,
        "headlineSmall" to typography.headlineSmall,
        "titleLarge" to typography.titleLarge,
        "titleMedium" to typography.titleMedium,
        "titleSmall" to typography.titleSmall,
        "bodyLarge" to typography.bodyLarge,
        "bodyMedium" to typography.bodyMedium,
        "bodySmall" to typography.bodySmall,
        "labelLarge" to typography.labelLarge,
        "labelMedium" to typography.labelMedium,
        "labelSmall" to typography.labelSmall,
    )
}
