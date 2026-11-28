package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The app theme: petrol brand, cream or asphalt background. No dynamic color: the brand and
 * the accept and decline tokens must not change with the driver's wallpaper (#82).
 */
@Composable
fun DriverBreakTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = DriverBreakTypography,
        content = content,
    )
}

/**
 * The theme with the cream or asphalt behind every screen. The surface also gives text that sets
 * no color onBackground: without it, that text stays black on the dark theme's asphalt.
 */
@Composable
fun DriverBreakApp(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    DriverBreakTheme(darkTheme = darkTheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}

// Here, not in Color.kt: the token objects read BrandPetrol from Color.kt, so building the
// schemes there too would make the two classes initialize each other.
internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = LightTokens.Primary,
    onPrimary = LightTokens.OnPrimary,
    primaryContainer = LightTokens.PrimaryContainer,
    onPrimaryContainer = LightTokens.OnPrimaryContainer,
    inversePrimary = LightTokens.InversePrimary,
    secondary = LightTokens.Secondary,
    onSecondary = LightTokens.OnSecondary,
    secondaryContainer = LightTokens.SecondaryContainer,
    onSecondaryContainer = LightTokens.OnSecondaryContainer,
    tertiary = LightTokens.Tertiary,
    onTertiary = LightTokens.OnTertiary,
    tertiaryContainer = LightTokens.TertiaryContainer,
    onTertiaryContainer = LightTokens.OnTertiaryContainer,
    background = LightTokens.Background,
    onBackground = LightTokens.OnBackground,
    surface = LightTokens.Surface,
    onSurface = LightTokens.OnSurface,
    surfaceVariant = LightTokens.SurfaceVariant,
    onSurfaceVariant = LightTokens.OnSurfaceVariant,
    surfaceTint = LightTokens.Primary,
    inverseSurface = LightTokens.InverseSurface,
    inverseOnSurface = LightTokens.InverseOnSurface,
    error = LightTokens.Error,
    onError = LightTokens.OnError,
    errorContainer = LightTokens.ErrorContainer,
    onErrorContainer = LightTokens.OnErrorContainer,
    outline = LightTokens.Outline,
    outlineVariant = LightTokens.OutlineVariant,
    surfaceBright = LightTokens.SurfaceBright,
    surfaceDim = LightTokens.SurfaceDim,
    surfaceContainerLowest = LightTokens.SurfaceContainerLowest,
    surfaceContainerLow = LightTokens.SurfaceContainerLow,
    surfaceContainer = LightTokens.SurfaceContainer,
    surfaceContainerHigh = LightTokens.SurfaceContainerHigh,
    surfaceContainerHighest = LightTokens.SurfaceContainerHighest,
)

internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = DarkTokens.Primary,
    onPrimary = DarkTokens.OnPrimary,
    primaryContainer = DarkTokens.PrimaryContainer,
    onPrimaryContainer = DarkTokens.OnPrimaryContainer,
    inversePrimary = DarkTokens.InversePrimary,
    secondary = DarkTokens.Secondary,
    onSecondary = DarkTokens.OnSecondary,
    secondaryContainer = DarkTokens.SecondaryContainer,
    onSecondaryContainer = DarkTokens.OnSecondaryContainer,
    tertiary = DarkTokens.Tertiary,
    onTertiary = DarkTokens.OnTertiary,
    tertiaryContainer = DarkTokens.TertiaryContainer,
    onTertiaryContainer = DarkTokens.OnTertiaryContainer,
    background = DarkTokens.Background,
    onBackground = DarkTokens.OnBackground,
    surface = DarkTokens.Surface,
    onSurface = DarkTokens.OnSurface,
    surfaceVariant = DarkTokens.SurfaceVariant,
    onSurfaceVariant = DarkTokens.OnSurfaceVariant,
    surfaceTint = DarkTokens.Primary,
    inverseSurface = DarkTokens.InverseSurface,
    inverseOnSurface = DarkTokens.InverseOnSurface,
    error = DarkTokens.Error,
    onError = DarkTokens.OnError,
    errorContainer = DarkTokens.ErrorContainer,
    onErrorContainer = DarkTokens.OnErrorContainer,
    outline = DarkTokens.Outline,
    outlineVariant = DarkTokens.OutlineVariant,
    surfaceBright = DarkTokens.SurfaceBright,
    surfaceDim = DarkTokens.SurfaceDim,
    surfaceContainerLowest = DarkTokens.SurfaceContainerLowest,
    surfaceContainerLow = DarkTokens.SurfaceContainerLow,
    surfaceContainer = DarkTokens.SurfaceContainer,
    surfaceContainerHigh = DarkTokens.SurfaceContainerHigh,
    surfaceContainerHighest = DarkTokens.SurfaceContainerHighest,
)
