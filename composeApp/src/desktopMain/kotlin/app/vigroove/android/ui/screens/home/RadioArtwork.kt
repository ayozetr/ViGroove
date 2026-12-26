package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.vigroove.android.utils.semiBold
import app.vigroove.core.data.RadioStation
import app.vigroove.core.ui.LocalAppearance
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue

/**
 * Portada de una emisora, con respaldo garantizado.
 *
 * Orden: la imagen que haya puesto el usuario y, si no hay, un cuadro generado con la inicial sobre un
 * color derivado del nombre. **Nunca un hueco vacío**: una lista de emisoras sin logo se ve rota, y la
 * mayoría no tienen logo.
 *
 * El color sale del propio nombre, así que es estable —la misma emisora tiene siempre el mismo color— y
 * distingue unas de otras de un vistazo sin depender de la red.
 */
@Composable
fun RadioArtwork(
    station: RadioStation?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val (colorPalette, _, _, thumbnailShape) = LocalAppearance.current
    val image = station?.imageUrl?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier.size(size).clip(thumbnailShape),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = null,
                modifier = Modifier.size(size).clip(thumbnailShape)
            )
            return@Box
        }

        val name = station?.name.orEmpty()
        val tint = remember(name) { colourFor(name) }
        Box(
            modifier = Modifier
                .size(size)
                .clip(thumbnailShape)
                .background(if (name.isEmpty()) colorPalette.background2 else tint)
        )
        BasicText(
            text = initialOf(name),
            style = LocalAppearance.current.typography.m.semiBold.copy(
                color = Color.White,
                fontSize = (size.value * 0.4f).sp
            )
        )
    }
}

/** Inicial para el cuadro: la primera letra o dígito del nombre; un guion si no hay nada legible. */
private fun initialOf(name: String): String =
    name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "–"

/**
 * Color estable a partir del nombre.
 *
 * Se recorre el HSL por el tono con `hashCode`, fijando saturación y luminosidad, para que todos los
 * colores generados tengan el mismo peso visual y el texto blanco encima siempre se lea.
 */
private fun colourFor(name: String): Color {
    if (name.isEmpty()) return Color(0xFF5A5A5A)
    val hue = (name.hashCode().absoluteValue % 360).toFloat()
    return hslToColor(hue, saturation = 0.45f, lightness = 0.42f)
}

private fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
    val c = (1f - kotlin.math.abs(2 * lightness - 1f)) * saturation
    val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
    val m = lightness - c / 2f
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}
