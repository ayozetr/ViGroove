package app.vigroove.android.ui.screens.playlist

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.BackButton
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.ConfirmationDialog
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.LayoutWithAdaptiveThumbnail
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.Menu
import app.vigroove.android.ui.components.themed.MenuEntry
import app.vigroove.android.ui.components.themed.PlaylistDownloadIcon
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.ui.items.SongItem
import app.vigroove.compose.reordering.animateItemPlacement
import app.vigroove.compose.reordering.draggedItem
import app.vigroove.compose.reordering.rememberReorderingState
import app.vigroove.compose.reordering.reorder
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.confirm_delete_playlist
import app.vigroove.composeapp.generated.resources.delete
import app.vigroove.composeapp.generated.resources.ellipsis_horizontal
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.enter_playlist_name_prompt
import app.vigroove.composeapp.generated.resources.pencil
import app.vigroove.composeapp.generated.resources.rename
import app.vigroove.composeapp.generated.resources.reorder
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.composeapp.generated.resources.trash
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.desktop.data.Database
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.playingSong
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import app.vigroove.android.ui.components.themed.adaptivePlaylistCover
import app.vigroove.android.ui.items.rememberPlaylistThumbnails

/**
 * Pantalla de una playlist **local** (Room): reproducir, encolar, reordenar arrastrando, quitar temas,
 * renombrar y borrar. Port de escritorio de `LocalPlaylistSongs` del original.
 */
@Composable
fun LocalPlaylistScreenDesktop(
    playlistId: Long,
    onBack: () -> Unit,
    onDelete: () -> Unit
) {
    val (colorPalette) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val (currentId, playing) = playingSong()
    val menuState = LocalMenuState.current

    val playlist by remember(playlistId) { Database.playlist(playlistId) }.collectAsState(initial = null)
    val songs by remember(playlistId) { Database.playlistSongs(playlistId) }.collectAsState(initial = emptyList())
    val playable = remember(songs) { songs.map { it.toPlayable() } }

    val lazyListState = rememberLazyListState()
    val reorderingState = rememberReorderingState(
        lazyListState = lazyListState,
        key = songs,
        onDragEnd = { from, to -> Database.movePlaylistSong(playlistId, from, to) },
        extraItemCount = 1 // la cabecera ocupa el primer item de la lista
    )

    var isRenaming by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    playlist?.let { current ->
        if (isRenaming) TextFieldDialog(
            hintText = stringResource(Res.string.enter_playlist_name_prompt),
            initialTextInput = current.name,
            onDismiss = { isRenaming = false },
            onAccept = { text -> Database.update(current.copy(name = text)) }
        )
        if (isDeleting) ConfirmationDialog(
            text = stringResource(Res.string.confirm_delete_playlist),
            onDismiss = { isDeleting = false },
            onConfirm = { Database.delete(current); onDelete() }
        )
    }

    // Portada grande: EXACTAMENTE la misma que sale en la rejilla de Playlists (la propia de la playlist si
    // la tiene, si no el mosaico 2×2 de sus temas). Antes esta cabecera sacaba la portada del primer tema y
    // la rejilla un mosaico: dos caras distintas para la misma playlist.
    val thumbnails = rememberPlaylistThumbnails(playlistId, playlist?.thumbnail)
    val thumbnailContent = adaptivePlaylistCover(thumbnails)

    Box(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackButton(onBack = onBack)
            }

            LayoutWithAdaptiveThumbnail(
                thumbnailContent = thumbnailContent,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
                        item(key = "header") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Header(title = playlist?.name.orEmpty()) {
                                    SecondaryTextButton(
                                        text = stringResource(Res.string.enqueue),
                                        enabled = playable.isNotEmpty(),
                                        onClick = { playable.forEach { controller?.enqueue(it) } }
                                    )

                                    PlaylistDownloadIcon(items = playable)

                                    HeaderIconButton(
                                        icon = Res.drawable.ellipsis_horizontal,
                                        color = colorPalette.text,
                                        onClick = {
                                            menuState.display {
                                                Menu {
                                                    MenuEntry(
                                                        icon = Res.drawable.pencil,
                                                        text = stringResource(Res.string.rename),
                                                        onClick = { menuState.hide(); isRenaming = true }
                                                    )
                                                    MenuEntry(
                                                        icon = Res.drawable.trash,
                                                        text = stringResource(Res.string.delete),
                                                        onClick = { menuState.hide(); isDeleting = true }
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }

                                if (!isLandscape) thumbnailContent()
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
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // Quitar de la playlist.
                                        Box(
                                            modifier = Modifier.size(32.dp).clip(CircleShape)
                                                .clickable { Database.removeFromPlaylist(song.id, playlistId, index) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                painter = painterResource(Res.drawable.close),
                                                contentDescription = null,
                                                colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        // Asa de arrastre para reordenar.
                                        Box(
                                            modifier = Modifier.size(32.dp).reorder(reorderingState, index),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                painter = painterResource(Res.drawable.reorder),
                                                contentDescription = null,
                                                colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .animateItemPlacement(reorderingState)
                                    .draggedItem(reorderingState, index)
                                    .background(colorPalette.background0)
                                    .clickable { controller?.forcePlayAtIndex(playable, index) }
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
}

/** Convierte la entidad [Song] de Room en el modelo de reproducción de la UI. */
private fun Song.toPlayable() = PlayableItem(
    id = id,
    title = title,
    artist = artistsText,
    artworkUrl = thumbnailUrl,
    durationText = durationText,
    explicit = explicit
)
