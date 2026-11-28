package com.elotmanik.driverbreak.core.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Driver Break colors (#81, #82). res/values/colors.xml and res/values-night/colors.xml
 * hold the same hex values for the XML theme, the bubble and the notification.
 * ThemeColorsResourceTest and ThemeResourcesTest check that both sides match, and
 * ContrastTest checks the WCAG ratios listed in docs/THEME.md.
 */

/** Petrol blue brand. Not M3 violet, not a teal close to accept, not a Maps road blue. */
val BrandPetrol = Color(0xFF0E4D61)

/** Light scheme: cream background. Values without a row in #82 are derived neutrals, see docs/THEME.md. */
object LightTokens {
    val Primary = BrandPetrol
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFBDE9FF)
    val OnPrimaryContainer = Color(0xFF001F2A)
    val InversePrimary = Color(0xFF86D1EA)
    val Secondary = Color(0xFF565F71)
    val OnSecondary = Color(0xFFFFFFFF)
    val SecondaryContainer = Color(0xFFFFDDB3)
    val OnSecondaryContainer = Color(0xFF2C1700)
    val Tertiary = Color(0xFF8B5000)
    val OnTertiary = Color(0xFFFFFFFF)
    val TertiaryContainer = Color(0xFFFFDCBE)
    val OnTertiaryContainer = Color(0xFF2D1600)
    val Error = Color(0xFFBA1A1A)
    val OnError = Color(0xFFFFFFFF)
    val ErrorContainer = Color(0xFFFFDAD6)
    val OnErrorContainer = Color(0xFF410002)
    val Background = Color(0xFFF4F1EC)
    val OnBackground = Color(0xFF1A1C1B)
    val Surface = Color(0xFFF4F1EC)
    val OnSurface = Color(0xFF1A1C1B)
    val SurfaceVariant = Color(0xFFDAE5E1)
    val OnSurfaceVariant = Color(0xFF3F4947)
    val InverseSurface = Color(0xFF2F3130)
    val InverseOnSurface = Color(0xFFF1F1EC)
    val Outline = Color(0xFF5C6664)
    val OutlineVariant = Color(0xFFBEC9C6)
    val SurfaceBright = Color(0xFFF4F1EC)
    val SurfaceDim = Color(0xFFD9D6D1)
    val SurfaceContainerLowest = Color(0xFFFFFFFF)
    val SurfaceContainerLow = Color(0xFFFAF7F2)
    val SurfaceContainer = Color(0xFFEEEBE6)
    val SurfaceContainerHigh = Color(0xFFE8E5E0)
    val SurfaceContainerHighest = Color(0xFFE2DFDA)
}

/** Dark scheme: asphalt background. */
object DarkTokens {
    val Primary = Color(0xFF86D1EA)
    val OnPrimary = Color(0xFF003544)
    val PrimaryContainer = BrandPetrol
    val OnPrimaryContainer = Color(0xFFBDE9FF)
    val InversePrimary = BrandPetrol
    val Secondary = Color(0xFFBEC6DC)
    val OnSecondary = Color(0xFF283141)
    val SecondaryContainer = Color(0xFF613E00)
    val OnSecondaryContainer = Color(0xFFFFDDB3)
    val Tertiary = Color(0xFFFFB870)
    val OnTertiary = Color(0xFF4A2800)
    val TertiaryContainer = Color(0xFF6A3C00)
    val OnTertiaryContainer = Color(0xFFFFDCBE)
    val Error = Color(0xFFFFB4AB)
    val OnError = Color(0xFF690005)
    val ErrorContainer = Color(0xFF93000A)
    val OnErrorContainer = Color(0xFFFFDAD6)
    val Background = Color(0xFF121413)
    val OnBackground = Color(0xFFE3E3DE)
    val Surface = Color(0xFF121413)
    val OnSurface = Color(0xFFE3E3DE)
    val SurfaceVariant = Color(0xFF3F4947)
    val OnSurfaceVariant = Color(0xFFBEC9C6)
    val InverseSurface = Color(0xFFE3E3DE)
    val InverseOnSurface = Color(0xFF2F3130)
    val Outline = Color(0xFF899390)
    val OutlineVariant = Color(0xFF3F4947)
    val SurfaceBright = Color(0xFF383A39)
    val SurfaceDim = Color(0xFF121413)
    val SurfaceContainerLowest = Color(0xFF0D0F0E)
    val SurfaceContainerLow = Color(0xFF1A1C1B)
    val SurfaceContainer = Color(0xFF1E201F)
    val SurfaceContainerHigh = Color(0xFF282B2A)
    val SurfaceContainerHighest = Color(0xFF333535)
}

/**
 * Accept and decline, the same in the light app, the dark app, the offer screen and the bubble,
 * for muscle memory. Never taken from the color scheme. Plain [LightTokens.Error] stays for real errors.
 */
object ActionTokens {
    val Accept = Color(0xFF146C2E)
    val OnAccept = Color(0xFFFFFFFF)

    /** Around accept everywhere: accept alone is 2.83:1 on the asphalt, under WCAG 1.4.11. */
    val AcceptRing = Color(0xFFFFFFFF)
    val AcceptRingWidth = 2.dp

    /** Tonal, not a filled red. */
    val Decline = Color(0xFFFFDAD6)
    val OnDecline = Color(0xFF8C0009)

    /** Around decline everywhere: decline alone is 1.15:1 on the cream. */
    val DeclineBorder = Color(0xFF8C0009)
    val DeclineBorderWidth = 2.dp
}

/** The bubble over Waze or Maps. It does not follow the app's light or dark theme. */
object OverlayTokens {
    val Disc = BrandPetrol
    val OnDisc = Color(0xFFFFFFFF)
    val DiscRing = Color(0xFFFFFFFF)
    val DiscRingWidth = 2.dp
    val DiscShadow = 6.dp
    val DetailsBackground = Color(0xF0121413)
    val OnDetails = Color(0xFFFFFFFF)
}
