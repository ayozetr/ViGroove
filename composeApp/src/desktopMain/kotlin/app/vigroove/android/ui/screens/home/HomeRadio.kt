package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.onClick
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.ConfirmationDialog
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.HeaderSearchButton
import app.vigroove.android.ui.components.themed.Menu
import app.vigroove.android.ui.components.themed.MenuEntry
import app.vigroove.android.ui.components.themed.matchesFilter
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.add
import app.vigroove.composeapp.generated.resources.add_station
import app.vigroove.composeapp.generated.resources.copy_stream_url
import app.vigroove.composeapp.generated.resources.edit_station
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.format_delete_station_confirm
import app.vigroove.composeapp.generated.resources.grid
import app.vigroove.composeapp.generated.resources.heart
import app.vigroove.composeapp.generated.resources.heart_outline
import app.vigroove.composeapp.generated.resources.list
import app.vigroove.composeapp.generated.resources.mark_as_favorite
import app.vigroove.composeapp.generated.resources.no_stations
import app.vigroove.composeapp.generated.resources.pencil
import app.vigroove.composeapp.generated.resources.radio
import app.vigroove.composeapp.generated.resources.remove_station
import app.vigroove.composeapp.generated.resources.share_social
import app.vigroove.composeapp.generated.resources.trash
import app.vigroove.composeapp.generated.resources.unmark_as_favorite
import app.vigroove.core.data.RadioStation
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.RadioLibrary
import app.vigroove.desktop.data.RadioPreferences
import app.vigroove.desktop.data.toPlayable
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.playingSong
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Pestaña "Radio": las emisoras que el usuario ha añadido.
 *
 * Hermana de "Local" en estructura, pero con dos diferencias que vienen de lo que es una radio: no hay
 * orden por tiempo escuchado (no se registra) y el contenido lo pone el usuario, así que el estado vacío
 * tiene que explicar cómo llenarlo en vez de limitarse a decir que está vacío.
 */
@Composable
fun HomeRadio(modifier: Modifier = Modifier) {
    val controller = LocalPlayerController.current
    val clipboard = LocalClipboardManager.current
    val menuState = LocalMenuState.current
    // La emisora pendiente de confirmar el borrado. Borrar era la única acción del menú sin vuelta atrás.
    var deleting by remember { mutableStateOf<RadioStation?>(null) }
    val (colorPalette, typography) = LocalAppearance.current
    val (currentId, playing) = playingSong()

    val stations by RadioLibrary.stations.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<RadioStation?>(null) }
    var adding by remember { mutableStateOf(false) }

    val visible = remember(stations, filter) {
        stations.filter { matchesFilter(filter, it.name, it.tags) }
    }
    val lazyGridState = rememberLazyGridState()

    if (adding) AddStationDialog(
        onDismiss = { adding = false },
        onAdd = { RadioLibrary.addAll(it) }
    )

    editing?.let { station ->
        EditStationDialog(
            station = station,
            onDismiss = { editing = null },
            onSave = {
                RadioLibrary.update(it)
                editing = null
            }
        )
    }

    deleting?.let { station ->
        ConfirmationDialog(
            text = stringResource(Res.string.format_delete_station_confirm, station.name),
            onDismiss = { deleting = null },
            onConfirm = {
                RadioLibrary.remove(station.id)
                deleting = null
            }
        )
    }

    Box(modifier = modifier.fillMaxSize().background(colorPalette.background0)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(
                title = stringResource(Res.string.radio),
                actionsContent = {
                    if (stations.isNotEmpty()) {
                        HeaderSearchButton(query = filter, onQueryChange = { filter = it })
                    }
                    if (stations.isNotEmpty()) HeaderIconButton(
                        icon = if (RadioPreferences.asGrid) Res.drawable.grid else Res.drawable.list,
                        color = colorPalette.text,
                        onClick = { RadioPreferences.asGrid = !RadioPreferences.asGrid }
                    )
                    // UN solo botón, al contrario que en el móvil: aquí el diálogo ya lleva dentro el
                    // "Añadir por URL" debajo de los resultados del directorio, así que un segundo icono
                    // en la cabecera llevaría al mismo sitio. En el móvil no hay ese cambio dentro del
                    // diálogo, y por eso allí sí van dos.
                    HeaderIconButton(
                        icon = Res.drawable.add,
                        color = colorPalette.text,
                        onClick = { adding = true }
                    )
                }
            )

            when {
                stations.isEmpty() -> EmptyRadio(stringResource(Res.string.no_stations))

                visible.isEmpty() -> EmptyRadio("Nothing matches that filter")

                // Una sola columna ES la vista de lista, así el mismo grid sirve para los dos modos y no
                // hay dos árboles de composición ni dos estados de scroll que mantener sincronizados.
                else -> LazyVerticalGrid(
                    state = lazyGridState,
                    columns = if (RadioPreferences.asGrid) GridCells.Adaptive(GRID_ITEM_WIDTH)
                    else GridCells.Fixed(1),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
                ) {
                    itemsIndexed(visible, key = { _, s -> s.id }) { index, station ->
                        StationItem(
                            station = station,
                            alternative = RadioPreferences.asGrid,
                            isPlaying = playing && currentId == station.playableId,
                            onClick = {
                                // Toda la lista va a la cola: así "siguiente" salta de emisora en emisora,
                                // que es lo que se espera de una radio, y no a la nada.
                                controller?.forcePlayAtIndex(visible.map { it.toPlayable() }, index)
                            },
                            onRightClick = {
                                menuState.display {
                                    Menu {
                                        MenuEntry(
                                            icon = Res.drawable.enqueue,
                                            text = stringResource(Res.string.enqueue),
                                            onClick = {
                                                controller?.enqueue(station.toPlayable())
                                                menuState.hide()
                                            }
                                        )
                                        MenuEntry(
                                            icon = if (station.favorite) Res.drawable.heart
                                            else Res.drawable.heart_outline,
                                            text = stringResource(
                                                if (station.favorite) Res.string.unmark_as_favorite
                                                else Res.string.mark_as_favorite
                                            ),
                                            onClick = {
                                                RadioLibrary.toggleFavorite(station.id)
                                                menuState.hide()
                                            }
                                        )
                                        MenuEntry(
                                            icon = Res.drawable.pencil,
                                            text = stringResource(Res.string.edit_station),
                                            onClick = {
                                                editing = station
                                                menuState.hide()
                                            }
                                        )
                                        MenuEntry(
                                            icon = Res.drawable.share_social,
                                            text = stringResource(Res.string.copy_stream_url),
                                            secondaryText = station.streamUrl,
                                            onClick = {
                                                clipboard.setText(AnnotatedString(station.streamUrl))
                                                menuState.hide()
                                            }
                                        )
                                        MenuEntry(
                                            icon = Res.drawable.trash,
                                            text = stringResource(Res.string.remove_station),
                                            onClick = {
                                                // Se cierra el menú y se pregunta: el clic derecho está a un
                                                // milímetro del izquierdo y esto no se puede deshacer.
                                                menuState.hide()
                                                deleting = station
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        if (stations.isNotEmpty()) FloatingActionsContainerWithScrollToTop(
            lazyGridState = lazyGridState,
            icon = Res.drawable.add,
            onClick = { adding = true }
        )
    }
}

@Composable
private fun EmptyRadio(message: String, modifier: Modifier = Modifier) {
    val (colorPalette, typography) = LocalAppearance.current
    Box(
        modifier = modifier.fillMaxSize().background(colorPalette.background0),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RadioArtwork(station = null, size = 64.dp)
            Spacer(Modifier.height(16.dp))
            BasicText(
                text = message,
                style = typography.s.secondary.center.copy(color = colorPalette.textSecondary),
                modifier = Modifier.fillMaxWidth(0.6f)
            )
        }
    }
}

/** Ancho de una tarjeta en la rejilla: la portada más su margen. */
private val GRID_ITEM_WIDTH = 132.dp

/**
 * Una emisora, en fila o en tarjeta.
 *
 * [alternative] es el nombre que ya usa el resto de la app para "vista de rejilla", y hace lo mismo:
 * portada grande arriba y el nombre debajo, en vez de miniatura a la izquierda y texto al lado.
 */
@Composable
private fun StationItem(
    station: RadioStation,
    alternative: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier
) = if (alternative) StationCard(station, isPlaying, onClick, onRightClick, modifier)
else StationRow(station, isPlaying, onClick, onRightClick, modifier)

/** Tarjeta de la rejilla: portada cuadrada, nombre debajo y el corazón si es favorita. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationCard(
    station: RadioStation,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val size = GRID_ITEM_WIDTH - 16.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(thumbnailShape)
            .clickable(onClick = onClick)
            .onClick(matcher = PointerMatcher.mouse(PointerButton.Secondary), onClick = onRightClick)
            .padding(8.dp)
            .width(size)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            RadioArtwork(station = station, size = size)
            if (station.favorite) Image(
                painter = painterResource(Res.drawable.heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.accent),
                modifier = Modifier.padding(6.dp).size(16.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = station.name,
            style = (if (isPlaying) typography.xxs.semiBold else typography.xxs).copy(
                color = if (isPlaying) colorPalette.accent else colorPalette.text
            ).center,
            // Dos líneas: los nombres del directorio son largos ("Cadena SER - Ràdio Barcelona") y con una
            // sola se cortaban justo donde está lo que las distingue.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Una fila de la lista: portada, nombre y (si los hay) los tags como texto secundario. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationRow(
    station: RadioStation,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(thumbnailShape)
            .clickable(onClick = onClick)
            .onClick(matcher = PointerMatcher.mouse(PointerButton.Secondary), onClick = onRightClick)
            .padding(vertical = 6.dp)
    ) {
        RadioArtwork(station = station, size = Dimensions.thumbnails.song)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = station.name,
                style = (if (isPlaying) typography.xs.semiBold else typography.xs).copy(
                    color = if (isPlaying) colorPalette.accent else colorPalette.text
                ),
                maxLines = 1
            )
            station.tags?.takeIf { it.isNotBlank() }?.let {
                BasicText(
                    text = it,
                    style = typography.xxs.secondary.copy(color = colorPalette.textSecondary),
                    maxLines = 1
                )
            }
        }

        // Las favoritas ya salen arriba, pero eso no se aprecia con la lista filtrada ni a media altura.
        if (station.favorite) Image(
            painter = painterResource(Res.drawable.heart),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.accent),
            modifier = Modifier.padding(horizontal = 8.dp).size(16.dp)
        )
    }
}
