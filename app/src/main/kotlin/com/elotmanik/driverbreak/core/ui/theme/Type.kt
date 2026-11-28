package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Roboto: Android's system sans-serif. No font file is bundled. */
val Roboto: FontFamily = FontFamily.SansSerif

/**
 * The Material 3 type scale in Roboto. Every size and line height is in sp, so text follows
 * the driver's font size setting. Containers around text must grow with it: give them a
 * minimum size, never a fixed size in dp.
 */
val DriverBreakTypography = Typography(
    displayLarge = style(FontWeight.Normal, 57, 64, -0.25),
    displayMedium = style(FontWeight.Normal, 45, 52, 0.0),
    displaySmall = style(FontWeight.Normal, 36, 44, 0.0),
    headlineLarge = style(FontWeight.Normal, 32, 40, 0.0),
    headlineMedium = style(FontWeight.Normal, 28, 36, 0.0),
    headlineSmall = style(FontWeight.Normal, 24, 32, 0.0),
    titleLarge = style(FontWeight.Normal, 22, 28, 0.0),
    titleMedium = style(FontWeight.Medium, 16, 24, 0.15),
    titleSmall = style(FontWeight.Medium, 14, 20, 0.1),
    bodyLarge = style(FontWeight.Normal, 16, 24, 0.5),
    bodyMedium = style(FontWeight.Normal, 14, 20, 0.25),
    bodySmall = style(FontWeight.Normal, 12, 16, 0.4),
    labelLarge = style(FontWeight.Medium, 14, 20, 0.1),
    labelMedium = style(FontWeight.Medium, 12, 16, 0.5),
    labelSmall = style(FontWeight.Medium, 11, 16, 0.5),
)

private fun style(weight: FontWeight, size: Int, lineHeight: Int, letterSpacing: Double) = TextStyle(
    fontFamily = Roboto,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
)
