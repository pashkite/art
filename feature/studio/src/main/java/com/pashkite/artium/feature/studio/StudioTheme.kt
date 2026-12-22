package com.pashkite.artium.feature.studio

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/*
 * OLED studio tokens. True black behind the canvas, then three raised steps:
 *   StudioBlack   #000000  canvas surround, screen background
 *   StudioBar     #0E0E10  top bar, tool strips
 *   StudioPanel   #16161A  docked panels, sheets
 *   StudioRaised  #1F1F24  raised controls, dividers, chips
 * The same four values are the app's dark theme tokens (app/ui/theme/Color.kt).
 */
internal val StudioBlack = Color(0xFF000000)
internal val StudioBar = Color(0xFF0E0E10)
internal val StudioPanel = Color(0xFF16161A)
internal val StudioRaised = Color(0xFF1F1F24)

/** Dark studio palette (OLED). */
internal val StudioDarkColors = darkColorScheme(
    primary = Color(0xFF5B8DEF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2B3A5C),
    onPrimaryContainer = Color(0xFFE6E6E8),
    secondaryContainer = StudioRaised,
    onSecondaryContainer = Color(0xFFE6E6E8),
    background = StudioBlack,
    onBackground = Color(0xFFE6E6E8),
    surface = StudioBar,
    onSurface = Color(0xFFE6E6E8),
    surfaceVariant = StudioPanel,
    onSurfaceVariant = Color(0xFFA9A9B0),
    surfaceContainerLowest = StudioBlack,
    surfaceContainerLow = StudioBar,
    surfaceContainer = StudioPanel,
    surfaceContainerHigh = StudioPanel,
    surfaceContainerHighest = StudioRaised,
    outline = Color(0xFF3A3A42),
    outlineVariant = StudioRaised,
    // Elevated surfaces keep the OLED token greys instead of being lifted with a blue tint.
    surfaceTint = Color.Transparent,
)

internal val PanelBg = StudioPanel
internal val StripBg = StudioBar
internal val Divider = StudioRaised
internal val Selected = StudioDarkColors.primaryContainer

/** Height of the single studio top bar. */
internal val StudioBarHeight = 48.dp

/** Minimum touch target for every studio tool and header button. */
internal val StudioTouchTarget = 48.dp

/** Tabular (fixed-width) digits so sizes, percentages, dimensions and times do not jitter while they change. */
internal fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = "tnum")
