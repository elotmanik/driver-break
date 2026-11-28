# Theme and tokens

The theme decided in #81 and built in #82. The code is in `app/src/main/kotlin/com/elotmanik/driverbreak/core/ui/theme/`.

## Where the values live

| File | Holds |
| --- | --- |
| `Color.kt` | `BrandPetrol`, `LightTokens`, `DarkTokens`, `ActionTokens` (accept and decline), `OverlayTokens` (the bubble) |
| `Type.kt` | `DriverBreakTypography`: the Material 3 type scale in Roboto, every size and line height in sp |
| `Theme.kt` | `DriverBreakTheme`, the light and dark `ColorScheme`s (no dynamic color), and `DriverBreakApp`, the theme with a cream or asphalt `Surface` that `MainActivity` uses, so text without a color gets `onBackground` |
| `res/values/colors.xml` | The light scheme (`theme_*`), `action_*`, `overlay_*` and `brand_petrol` |
| `res/values-night/colors.xml` | The dark scheme only (`theme_*`). `action_*` and `overlay_*` are never overridden |
| `res/values/dimens.xml` | The 2 dp accept ring and decline border, the bubble's 2 dp ring and 6 dp shadow |
| `res/values/themes.xml`, `res/values-night/themes.xml` | `Theme.DriverBreak`, from `Theme.Material3.DayNight.NoActionBar`, for the window before Compose draws |

Compose reads `Color.kt`. The bubble (`BubbleWindow`) and the notification accent read the resources. Both hold the same hex values:

- `ThemeColorsResourceTest` (JVM) parses the XML files and compares every token of `Color.kt` with its resource, both ways, and the dimens with the widths.
- `ThemeResourcesTest` (instrumented) compares the compiled resources with the tokens in the day and night configurations, checks the XML theme resolves to the brand colors, and that the Compose theme keeps the brand where dynamic color would take the wallpaper's.
- `BubbleOverlayTest` checks the bubble's pixels against those resources.

The old divergent colors (`#1B7F3B` / `#1B8A3A` for accept, `#B3261E` / `#C62828` for decline) are gone.

## Rules

- No dynamic color on the driver screens: the brand and the action tokens do not follow the wallpaper.
- Accept is always `#146C2E` with a 2 dp white ring, decline always `#FFDAD6` with `#8C0009` text and a 2 dp `#8C0009` border, in the light app, the dark app, the offer screen and the bubble. They are never taken from the color scheme.
- Plain `error` (`#BA1A1A`, `#FFB4AB` at night) is for real errors only. `#83DB8A` and `#93000A` are for states and containers, never for the action button.
- The bubble ignores the app theme: a `#0E4D61` disc with a 2 dp white ring and a 6 dp shadow, the same accept and decline. Its window keeps the shadow's width free on both sides of the icon; the icon is still placed where it was.
- The bubble's ✓, ✗ and disc keep their 48 dp and 64 dp minimum and grow to hold their 22 sp mark at the driver's font size (`BubbleFontScaleTest`). The size is computed when the bubble is created, so a font size changed during a search applies from the next one.
- Text uses the `MaterialTheme.typography` styles. Never fix a container's size in dp around text in sp: give it a minimum size so it grows with the font scale. `ThemeFontScaleTest` checks the styles and the offer's ✓ and ✗ at ×1.3 and ×2.0.

## Contrast

WCAG 2.x ratios from relative luminance, computed by `ContrastTest` (`./gradlew testDebugUnitTest --tests '*ContrastTest'`, which prints each ratio). Thresholds: text 4.5:1 (AA), 7:1 (AAA), non-text 3:1. The test fails if a pair falls under its level.

### Light

| Pair | Ratio | Level |
| --- | --- | --- |
| primary `#0E4D61` / onPrimary `#FFFFFF` | 9.32 | AAA |
| primaryContainer `#BDE9FF` / onPrimaryContainer `#001F2A` | 13.23 | AAA |
| secondary `#565F71` / onSecondary `#FFFFFF` | 6.42 | AA |
| secondaryContainer `#FFDDB3` / onSecondaryContainer `#2C1700` (distance chip) | 13.21 | AAA |
| tertiary `#8B5000` / onTertiary `#FFFFFF` | 6.47 | AA |
| tertiaryContainer `#FFDCBE` / onTertiaryContainer `#2D1600` | 13.24 | AAA |
| error `#BA1A1A` / onError `#FFFFFF` | 6.46 | AA |
| errorContainer `#FFDAD6` / onErrorContainer `#410002` | 13.26 | AAA |
| surface `#F4F1EC` / onSurface `#1A1C1B` | 15.21 | AAA |
| surface / onSurfaceVariant `#3F4947` | 8.26 | AAA |
| surface / outline `#5C6664` (non-text) | 5.27 | ≥ 3 |
| surface / primary (brand icon) | 8.27 | AAA |

### Dark

| Pair | Ratio | Level |
| --- | --- | --- |
| primary `#86D1EA` / onPrimary `#003544` | 7.74 | AAA |
| surface `#121413` / primary | 10.85 | AAA |
| primaryContainer `#0E4D61` / onPrimaryContainer `#BDE9FF` | 7.22 | AAA |
| secondary `#BEC6DC` / onSecondary `#283141` | 7.66 | AAA |
| secondaryContainer `#613E00` / onSecondaryContainer `#FFDDB3` | 7.39 | AAA |
| tertiary `#FFB870` / onTertiary `#4A2800` | 7.74 | AAA |
| tertiaryContainer `#6A3C00` / onTertiaryContainer `#FFDCBE` | 7.19 | AAA |
| error `#FFB4AB` / onError `#690005` | 7.72 | AAA |
| errorContainer `#93000A` / onErrorContainer `#FFDAD6` | 7.24 | AAA |
| surface / onSurface `#E3E3DE` | 14.37 | AAA |
| surface / onSurfaceVariant `#BEC9C6` | 10.89 | AAA |
| surface / outline `#899390` (non-text) | 5.85 | ≥ 3 |

### Accept, decline and the bubble

| Pair | Ratio | Level |
| --- | --- | --- |
| accept `#146C2E` / onAccept `#FFFFFF` | 6.53 | AA |
| decline `#FFDAD6` / onDecline `#8C0009` | 7.67 | AAA |
| cream `#F4F1EC` / decline border `#8C0009` | 8.80 | ≥ 3 |
| asphalt `#121413` / accept ring `#FFFFFF` | 18.50 | ≥ 3 |
| disc `#0E4D61` / its mark `#FFFFFF` | 9.32 | AAA |

Without their edge, accept on the asphalt is 2.83:1 and decline on the cream 1.15:1, both under WCAG 1.4.11. That is why the ring and the border are part of the tokens everywhere, and `ContrastTest` checks it.

### Values not in #82

#82 gives the brand, container, surface, outline and action values. The remaining Material 3 roles are derived so no default violet is left: `surfaceVariant`, `outlineVariant`, `inverseSurface`, `inverseOnSurface`, `inversePrimary`, the `surfaceContainer*` steps and `surfaceDim` / `surfaceBright` are neutrals around the cream and the asphalt, and the dark `secondary`, `tertiaryContainer` and `error` roles are the Material 3 dark tones of their light value. `ThemeTokensTest` checks none of them is the default violet.
