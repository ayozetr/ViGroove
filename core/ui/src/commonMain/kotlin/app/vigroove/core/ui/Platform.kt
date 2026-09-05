package app.vigroove.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily

// Platform boundary for the design system.
//
// On Android these delegate to the original Android implementations (androidx.palette,
// downloadable Google Fonts, window/system-bar control). On Desktop they are lightweight
// JVM implementations (Poppins from classpath, no system bars, dynamic color deferred).
//
// A plain comment and not KDoc: this documents the FILE, and KDoc must attach to a declaration.

/**
 * Extracts an accent color from the given artwork.
 * Android: androidx.palette. Desktop: deferred (returns null → falls back to the default accent).
 */
expect fun dynamicAccentColorOf(image: ImageBitmap?, isDark: Boolean): Hsl?

/** Builds the [FontFamily] backing a [BuiltInFontFamily] for the current platform. */
expect fun fontFamilyOf(family: BuiltInFontFamily): FontFamily

/**
 * Builds the platform-specific [PlatformTextStyle].
 * Android honours `includeFontPadding`; Desktop has no such concept (returns null).
 */
expect fun platformTextStyleFor(includeFontPadding: Boolean): PlatformTextStyle?

/** Whether downloadable Google Fonts are available. Always false on Desktop. */
@Composable
expect fun googleFontsAvailable(): Boolean

/** Applies the system-bar (status/navigation) appearance. No-op on Desktop. */
@Composable
expect fun SystemBarAppearance(palette: ColorPalette)

expect val isAtLeastAndroid6: Boolean
expect val isAtLeastAndroid7: Boolean
expect val isAtLeastAndroid8: Boolean
expect val isAtLeastAndroid9: Boolean
expect val isAtLeastAndroid10: Boolean
expect val isAtLeastAndroid11: Boolean
expect val isAtLeastAndroid12: Boolean
expect val isAtLeastAndroid13: Boolean
expect val isAtLeastAndroid17: Boolean
