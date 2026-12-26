package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vigroove.android.LocalPlayerAwareWindowInsets
import app.vigroove.android.LocalPlayerServiceBinder
import app.vigroove.android.R
import app.vigroove.android.preferences.UIStatePreferences
import app.vigroove.android.service.RadioLibrary
import app.vigroove.android.service.asMediaItem
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.ui.screens.Route
import app.vigroove.android.utils.center
import app.vigroove.android.utils.forcePlayAtIndex
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.parseStationLines
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue

/**
 * Pestaña "Radio" del móvil: las mismas emisoras que ve el coche.
 *
 * La lista y su fichero los lleva `RadioLibrary`, compartido con Android Auto, así que lo que se añada aquí
 * aparece allí sin más (y al revés). Pulsar una emisora encola TODAS: así "siguiente" —en el móvil o en el
 * volante— salta de emisora en emisora en vez de quedarse sin nada detrás.
 */
@Route
@Composable
fun HomeRadio(modifier: Modifier = Modifier) {
    val (colorPalette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val stations by RadioLibrary.stations.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var addingManually by remember { mutableStateOf(false) }
    val lazyGridState = rememberLazyGridState()

    // Buscar en el directorio es la vía principal; pegar URLs, la salida para lo que no está en él —que en
    // el caso de este usuario son PuroSabor y LaMueve, comprobado—. El parseo de lo pegado es el MISMO que
    // en escritorio (`parseStationLines` vive en `core:data`).
    if (adding) SearchStationsDialog(
        onDismiss = { adding = false },
        onAdd = { RadioLibrary.addAll(it) }
    )
    if (addingManually) TextFieldDialog(
        hintText = stringResource(R.string.paste_many_urls),
        singleLine = false,
        maxLines = 8,
        onDismiss = { addingManually = false },
        onAccept = { text ->
            RadioLibrary.addAll(
                parseStationLines(text, RadioLibrary::newId, RadioLibrary::hostOf)
            )
        },
        isTextInputValid = { parseStationLines(it, RadioLibrary::newId, RadioLibrary::hostOf).isNotEmpty() }
    )

    Box(modifier = modifier.fillMaxSize().background(colorPalette.background0)) {
        LazyVerticalGrid(
            state = lazyGridState,
            // Una sola columna ES la vista de lista: así el mismo `LazyVerticalGrid` sirve para las dos y
            // no hay que mantener dos árboles de composición ni dos estados de scroll.
            columns = if (UIStatePreferences.radiosAsGrid)
                GridCells.Adaptive(Dimensions.thumbnails.playlist + Dimensions.items.alternativePadding * 2)
            else GridCells.Fixed(1),
            contentPadding = LocalPlayerAwareWindowInsets.current
                .asPaddingValues(),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.items.alternativePadding),
            verticalArrangement = if (UIStatePreferences.radiosAsGrid)
                Arrangement.spacedBy(Dimensions.items.alternativePadding)
            else Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                Header(title = stringResource(R.string.radio)) {
                    HeaderIconButton(
                        icon = if (UIStatePreferences.radiosAsGrid) R.drawable.grid else R.drawable.list,
                        color = colorPalette.text,
                        onClick = { UIStatePreferences.radiosAsGrid = !UIStatePreferences.radiosAsGrid }
                    )
                    // Dos iconos DISTINTOS a propósito: los dos eran un "+" y no se distinguía cuál era
                    // cuál. El globo es "pegar una URL" (viene de fuera, de internet) y la lupa es buscar
                    // en el directorio.
                    HeaderIconButton(
                        icon = R.drawable.globe,
                        color = colorPalette.text,
                        onClick = { addingManually = true }
                    )
                    HeaderIconButton(
                        icon = R.drawable.search,
                        color = colorPalette.text,
                        onClick = { adding = true }
                    )
                }
            }

            if (stations.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                BasicText(
                    text = stringResource(R.string.no_stations),
                    style = typography.s.secondary.center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp)
                )
            }

            items(items = stations, key = { it.id }) { station ->
                StationItem(
                    station = station,
                    alternative = UIStatePreferences.radiosAsGrid,
                    onClick = {
                        val index = stations.indexOfFirst { it.id == station.id }.coerceAtLeast(0)
                        binder?.player?.forcePlayAtIndex(stations.map { it.asMediaItem() }, index)
                    },
                    // Mantener pulsado abre el menú; ya NO borra directamente.
                    onLongClick = {
                        menuState.display {
                            StationMenu(station = station, onDismiss = menuState::hide)
                        }
                    }
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyGridState = lazyGridState,
            icon = R.drawable.search,
            onClick = { adding = true }
        )
    }
}

/**
 * Una emisora, en fila o en tarjeta.
 *
 * [alternative] es el mismo nombre que usa el resto de la app para "vista de rejilla" (`PlaylistItem`,
 * `AlbumItem`…), y hace lo mismo: portada grande arriba y el nombre debajo, en vez de miniatura a la
 * izquierda y texto al lado.
 */
@Composable
private fun StationItem(
    station: RadioStation,
    alternative: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) = if (alternative) StationCard(station, onClick, onLongClick, modifier)
else StationRow(station, onClick, onLongClick, modifier)

/** Tarjeta de la rejilla: portada cuadrada, nombre debajo y el corazón si es favorita. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationCard(
    station: RadioStation,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    val size = Dimensions.thumbnails.playlist

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .padding(Dimensions.items.alternativePadding)
            .width(size)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            StationArtwork(station = station, size = size)
            if (station.favorite) Image(
                painter = painterResource(R.drawable.heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.accent),
                modifier = Modifier.padding(6.dp).size(16.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = station.name,
            style = typography.xxs.semiBold.center,
            // Dos líneas: los nombres del directorio son largos ("Cadena SER - Ràdio Barcelona") y con una
            // sola se cortaban justo donde está lo que las distingue.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationRow(
    station: RadioStation,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current

    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        StationArtwork(station = station, size = Dimensions.thumbnails.song)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(text = station.name, style = typography.xs.semiBold, maxLines = 1)
            station.tags?.takeIf { it.isNotBlank() }?.let {
                BasicText(text = it, style = typography.xxs.secondary, maxLines = 1)
            }
        }

        // Sin esto, las favoritas solo se distinguirían por salir arriba, y eso no se ve cuando la lista es
        // corta o ya estás a medio scroll.
        if (station.favorite) Image(
            painter = painterResource(R.drawable.heart),
            contentDescription = null,
            colorFilter = ColorFilter.tint(LocalAppearance.current.colorPalette.accent),
            modifier = Modifier.padding(start = 8.dp).size(16.dp)
        )
    }
}

/**
 * Portada de la emisora: la que puso el usuario o, si no hay, un cuadro con su inicial.
 *
 * El color sale del nombre, así que es siempre el mismo para una emisora y se distinguen de un vistazo sin
 * depender de la red — que en el coche es justo lo que no conviene dar por hecho.
 */
@Composable
fun StationArtwork(
    station: RadioStation?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val image = station?.imageUrl?.takeIf { it.isNotBlank() }

    Box(modifier = modifier.size(size).clip(thumbnailShape), contentAlignment = Alignment.Center) {
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = null,
                modifier = Modifier.size(size).clip(thumbnailShape)
            )
        } else {
            val name = station?.name.orEmpty()
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(thumbnailShape)
                    .background(if (name.isEmpty()) colorPalette.background2 else colourFor(name))
            )
            BasicText(
                text = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "–",
                style = typography.m.semiBold.copy(color = Color.White, fontSize = (size.value * 0.4f).sp)
            )
        }
    }
}

private fun colourFor(name: String): Color {
    if (name.isEmpty()) return Color(0xFF5A5A5A)
    val hue = (name.hashCode().absoluteValue % 360).toFloat()
    val c = (1f - kotlin.math.abs(2 * 0.42f - 1f)) * 0.45f
    val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
    val m = 0.42f - c / 2f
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
