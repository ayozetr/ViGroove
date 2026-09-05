package app.vigroove.android.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.BackButton
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.OrderIconButton
import app.vigroove.android.ui.components.themed.PlaylistDownloadIcon
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.SortIconButton
import app.vigroove.android.ui.components.themed.flip
import app.vigroove.android.ui.items.SongItem
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.favorites
import app.vigroove.composeapp.generated.resources.format_my_top_playlist
import app.vigroove.composeapp.generated.resources.history
import app.vigroove.composeapp.generated.resources.offline
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.composeapp.generated.resources.text
import app.vigroove.composeapp.generated.resources.time
import app.vigroove.composeapp.generated.resources.trending
import app.vigroove.core.data.enums.BuiltInPlaylist
import app.vigroove.core.data.enums.SongSortBy
import app.vigroove.core.data.enums.SortOrder
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.DataPreferences
import app.vigroove.desktop.data.Database
import app.vigroove.player.DownloadManager
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.playingSong
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

/**
 * Pantalla de una playlist **integrada** (Favoritos / Offline / Top / Historial), sobre Room.
 * Reproducir, encolar, mezclar; sin reordenar/renombrar/borrar (son listas dinámicas, no editables).
 */
@Composable
fun BuiltInPlaylistScreenDesktop(
    playlist: BuiltInPlaylist,
    onBack: () -> Unit
) {
    val (colorPalette) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val (currentId, playing) = playingSong()
    val menuState = LocalMenuState.current

    val topLength = DataPreferences.topListLength

    // Orden elegible en Favoritos y Offline. `Database.favorites` YA recibía criterio y sentido, pero aquí
    // iban clavados a DateAdded/Descending: los parámetros existían y no había forma de cambiarlos.
    // Top e Historial no lo llevan: su orden ES su definición (más escuchado / más reciente).
    val sortable = playlist == BuiltInPlaylist.Favorites || playlist == BuiltInPlaylist.Offline
    var sortBy by remember { mutableStateOf(SongSortBy.DateAdded) }
    var order by remember { mutableStateOf(SortOrder.Descending) }

    val songs by remember(playlist, topLength, sortBy, order) {
        when (playlist) {
            BuiltInPlaylist.Favorites -> Database.favorites(sortBy, order)

            BuiltInPlaylist.Offline -> Database.songs(sortBy, order)
                .map { list -> list.filter { DownloadManager.isDownloaded(it.id) } }

            BuiltInPlaylist.Top -> Database.songsByPlayTime(topLength)

            BuiltInPlaylist.History -> Database.history()
        }
    }.collectAsState(initial = emptyList())

    val playable = remember(songs) { songs.map { it.toPlayable() } }
    val lazyListState = rememberLazyListState()

    val title = when (playlist) {
        BuiltInPlaylist.Favorites -> stringResource(Res.string.favorites)
        BuiltInPlaylist.Offline -> stringResource(Res.string.offline)
        BuiltInPlaylist.Top -> stringResource(Res.string.format_my_top_playlist, DataPreferences.topListLength.toString())
        BuiltInPlaylist.History -> stringResource(Res.string.history)
    }

    Box(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackButton(onBack = onBack)
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
                    item(key = "header") {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Header(title = title) {
                                SecondaryTextButton(
                                    text = stringResource(Res.string.enqueue),
                                    enabled = playable.isNotEmpty(),
                                    onClick = { playable.forEach { controller?.enqueue(it) } }
                                )
                                PlaylistDownloadIcon(items = playable)
                                if (sortable) {
                                    SortIconButton(
                                        icon = Res.drawable.text,
                                        selected = sortBy == SongSortBy.Title,
                                        onClick = { sortBy = SongSortBy.Title }
                                    )
                                    SortIconButton(
                                        icon = Res.drawable.time,
                                        selected = sortBy == SongSortBy.DateAdded,
                                        onClick = { sortBy = SongSortBy.DateAdded }
                                    )
                                    SortIconButton(
                                        icon = Res.drawable.trending,
                                        selected = sortBy == SongSortBy.PlayTime,
                                        onClick = { sortBy = SongSortBy.PlayTime }
                                    )
                                    OrderIconButton(
                                        order,
                                        onClick = { order = order.flip() }
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                        SongItem(
                            thumbnailUrl = song.thumbnailUrl,
                            title = song.title,
                            authors = song.artistsText,
                            duration = song.durationText,
                            explicit = song.explicit,
                            thumbnailSize = Dimensions.thumbnails.song,
                            isPlaying = playing && currentId == song.id,
                            onRightClick = {
                                menuState.display { MediaItemMenu(song.toPlayable(), menuState::hide) }
                            },
                            modifier = Modifier.clickable { controller?.forcePlayAtIndex(playable, index) }
                        )
                    }

                    item { Spacer(Modifier.height(96.dp)) }
                }

                FloatingActionsContainerWithScrollToTop(
                    lazyListState = lazyListState,
                    icon = Res.drawable.shuffle,
                    onClick = { if (playable.isNotEmpty()) controller?.forcePlayAtIndex(playable.shuffled(), 0) }
                )
            }
        }
    }
}

private fun Song.toPlayable() = PlayableItem(
    id = id,
    title = title,
    artist = artistsText,
    artworkUrl = thumbnailUrl,
    durationText = durationText,
    explicit = explicit
)
