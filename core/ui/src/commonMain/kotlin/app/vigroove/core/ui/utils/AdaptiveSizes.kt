package app.vigroove.core.ui.utils

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** Ancho máximo de lo que en una tableta o en una ventana grande no gana nada estirándose. */
val maxContentWidth = 640.dp

/** Lo que ocupan la cabecera y el minirreproductor, que la portada no debe tapar. */
private val coverReservedHeight = 160.dp
private val minColumnWidth = 336.dp
private val minLandscapeWidth = 480.dp
private val maxDialogWidth = 480.dp

/** El tamaño de la ventana, que no es el de la pantalla: puede estar partida, o ser de escritorio. */
val windowSize: DpSize
    @Composable
    get() = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) }
    }

/** Más ancha que alta, y con sitio para dos cosas: media pantalla partida puede ser cuadrada y no tenerlo. */
val DpSize.fitsSideBySide get() = width >= height && width >= minLandscapeWidth

/**
 * El lado de la portada de un álbum o una lista. En horizontal va al lado de las canciones y en vertical encima, y en
 * los dos casos tiene que dejarles sitio: en un plegable o una tableta, el ancho o el alto enteros se lo quitaban.
 */
fun coverSize(maxWidth: Dp, maxHeight: Dp, window: DpSize): Dp =
    if (window.fitsSideBySide) minOf(maxHeight - coverReservedHeight, maxWidth * 0.4f).coerceAtLeast(0.dp)
    else minOf(maxWidth, window.height * 0.5f)

/** La parte del ancho de cada columna de canciones. Siempre asoma la siguiente, para que se vea que hay más. */
fun columnFraction(maxWidth: Dp): Float {
    val columns = (maxWidth / minColumnWidth).toInt()
    return if (columns < 2) 0.75f else 0.95f / columns
}

/** Cuántas columnas de al menos [minWidth] caben, sin bajar de [min]. */
fun columnCount(maxWidth: Dp, minWidth: Dp, min: Int = 1): Int = (maxWidth / minWidth).toInt().coerceAtLeast(min)

/** El margen de un diálogo. En una pantalla pequeña o tumbada, el de siempre se comía el contenido. */
fun dialogMargins(window: DpSize): DpSize = DpSize(
    width = if (window.width < 400.dp) 24.dp else 48.dp,
    height = if (window.height < 600.dp) 16.dp else 48.dp
)

@Composable
fun Modifier.dialogPadding(): Modifier = dialogMargins(windowSize).let {
    padding(horizontal = it.width, vertical = it.height).widthIn(max = maxDialogWidth)
}

/** Para lo que no puede crecer con la letra del sistema, como el minirreproductor: mejor algo menor que cortada. */
@Composable
fun LimitedFontScale(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current

    if (density.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
}
