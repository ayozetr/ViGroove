package app.vigroove.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import kotlin.math.abs
import kotlin.math.max

/**
 * Poppins loaded from the desktop classpath resources (`desktopMain/resources/font/...`).
 * Same five weights as the Android build, so the type looks identical.
 */
private val poppinsFontFamily: FontFamily by lazy {
    FontFamily(
        Font(resource = "font/poppins_w300.ttf", weight = FontWeight.Light),
        Font(resource = "font/poppins_w400.ttf", weight = FontWeight.Normal),
        Font(resource = "font/poppins_w500.ttf", weight = FontWeight.Medium),
        Font(resource = "font/poppins_w600.ttf", weight = FontWeight.SemiBold),
        Font(resource = "font/poppins_w700.ttf", weight = FontWeight.Bold)
    )
}

// Downloadable Google Fonts don't exist on Desktop; the non-Poppins built-ins fall back to Poppins.
actual fun fontFamilyOf(family: BuiltInFontFamily): FontFamily = when (family) {
    BuiltInFontFamily.System -> FontFamily.Default
    else -> poppinsFontFamily
}

// `includeFontPadding` is an Android-only text-rendering quirk; Desktop has no equivalent.
actual fun platformTextStyleFor(includeFontPadding: Boolean): PlatformTextStyle? = null

@Composable
actual fun googleFontsAvailable(): Boolean = false

/**
 * Extrae un color de acento "vibrante" de la carátula sin androidx.palette: muestrea la imagen
 * (rejilla ~32x32), puntúa cada píxel por saturación y cercanía a una luminosidad media, y devuelve
 * el más vibrante en HSL. Sustituto multiplataforma de `Palette.dominantSwatch` para desktop.
 */
actual fun dynamicAccentColorOf(image: ImageBitmap?, isDark: Boolean): Hsl? {
    val img = image ?: return null
    val pm = runCatching { img.toPixelMap() }.getOrNull() ?: return null
    if (pm.width == 0 || pm.height == 0) return null

    val stepX = max(1, pm.width / 32)
    val stepY = max(1, pm.height / 32)

    var best: Hsl? = null
    var bestScore = -1f

    var y = 0
    while (y < pm.height) {
        var x = 0
        while (x < pm.width) {
            val hsl = pm[x, y].hsl
            val (_, s, l) = hsl
            // Descarta casi-negro/casi-blanco; prioriza saturación y luminosidad media.
            if (l in 0.15f..0.85f) {
                val score = s * (1f - abs(l - 0.5f))
                if (score > bestScore) {
                    bestScore = score
                    best = hsl
                }
            }
            x += stepX
        }
        y += stepY
    }
    return best
}

@Composable
actual fun SystemBarAppearance(palette: ColorPalette) {
    // No hay barras de sistema en escritorio.
}

actual val isAtLeastAndroid6: Boolean = false
actual val isAtLeastAndroid7: Boolean = false
actual val isAtLeastAndroid8: Boolean = false
actual val isAtLeastAndroid9: Boolean = false
actual val isAtLeastAndroid10: Boolean = false
actual val isAtLeastAndroid11: Boolean = false
actual val isAtLeastAndroid12: Boolean = false
actual val isAtLeastAndroid13: Boolean = false
actual val isAtLeastAndroid17: Boolean = false
