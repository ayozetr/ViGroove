package app.vigroove

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vigroove.core.ui.BuiltInFontFamily
import app.vigroove.core.ui.ColorMode
import app.vigroove.core.ui.ColorSource
import app.vigroove.core.ui.Darkness
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.appearance

/**
 * Envuelve el contenido con el tema real de ViGroove (paleta + tipografía Poppins de core:ui),
 * leyendo la configuración de apariencia (color/modo/fuente/roundness) desde las preferencias.
 */
@Composable
fun ViGrooveTheme(
    source: ColorSource = ColorSource.Default,
    mode: ColorMode = ColorMode.System,
    darkness: Darkness = Darkness.Normal,
    fontFamily: BuiltInFontFamily = BuiltInFontFamily.Poppins,
    applyFontPadding: Boolean = false,
    thumbnailRoundness: Dp = 8.dp,
    image: ImageBitmap? = null,
    content: @Composable () -> Unit
) {
    val appearance = appearance(
        source = source,
        mode = mode,
        darkness = darkness,
        materialAccentColor = null,
        image = image,
        fontFamily = fontFamily,
        applyFontPadding = applyFontPadding,
        thumbnailRoundness = thumbnailRoundness
    )
    CompositionLocalProvider(LocalAppearance provides appearance, content = content)
}
