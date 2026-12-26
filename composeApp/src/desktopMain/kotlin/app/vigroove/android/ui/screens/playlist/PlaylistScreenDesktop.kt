package app.vigroove.android.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.BackButton
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.LayoutWithAdaptiveThumbnail
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.ui.components.themed.PlaylistDownloadIcon
import app.vigroove.android.ui.components.themed.PlaylistInfo
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.adaptiveThumbnailContent
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.utils.openInBrowser
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.bookmark
import app.vigroove.composeapp.generated.resources.bookmark_outline
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.share_social
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.desktop.data.Database
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.playingSong
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.models.bodies.ContinuationBody
import app.vigroove.providers.innertube.requests.playlistPage
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
fun PlaylistScreenDesktop(
    browseId: String,
    onBack: () -> Unit
) {
    val (colorPalette, _, _, thumbnailShape) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val (currentId, playing) = playingSong()

    var page by remember(browseId) { mutableStateOf<Innertube.PlaylistOrAlbumPage?>(null) }
    var failed by remember(browseId) { mutableStateOf(false) }
    var attempt by remember(browseId) { mutableIntStateOf(0) }
    LaunchedEffect(browseId, attempt) {
        failed = false
        // Carga COMPLETA: la primera página solo trae ~100 temas; se siguen las continuaciones hasta el final
        // (con un tope de páginas para playlists gigantes). Antes se quedaba truncada en el primer tramo.
        page = withContext(Dispatchers.IO) {
            val first = Innertube.playlistPage(BrowseBody(browseId = browseId))?.getOrNull()
                ?: return@withContext null
            val all = first.songsPage?.items.orEmpty().toMutableList()
            var continuation = first.songsPage?.continuation
            var depth = 0
            while (continuation != null && depth++ < 50) {
                val next = Innertube.playlistPage(ContinuationBody(continuation = continuation))?.getOrNull()
                    ?.takeUnless { it.items.isNullOrEmpty() } ?: break
                next.items?.let { all += it }
                continuation = next.continuation
            }
            first.copy(songsPage = Innertube.ItemsPage(items = all, continuation = null))
        }
        failed = page == null
    }

    // Estado "guardada en la biblioteca" (playlist local con este browseId), para el toggle del marcador.
    //
    // `remember(browseId)`: Room devuelve una instancia NUEVA de Flow en cada llamada, y `collectAsState` la
    // usa como clave — sin esto, cada recomposición cancelaba la colecta, la relanzaba y el valor volvía a
    // `null` mientras tanto. No era solo el parpadeo del marcador: el `onClick` de abajo lee este valor para
    // decidir si guarda o borra, así que pulsar en esa ventana **guardaba un duplicado en vez de quitarla**.
    val savedPlaylist by remember(browseId) { Database.playlistByBrowseId(browseId) }
        .collectAsState(initial = null)

    val songs = page?.songsPage?.items.orEmpty()
    val playable = remember(songs) { songs.mapNotNull { it.toPlayableItem() } }
    val lazyListState = rememberLazyListState()

    val thumbnailContent = adaptiveThumbnailContent(url = page?.thumbnail?.size(1200) ?: page?.thumbnail?.url)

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
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Cabecera: título a la izquierda + acciones a la derecha (como en ViTune).
                                Header(title = page?.title.orEmpty()) {
                                    SecondaryTextButton(
                                        text = stringResource(Res.string.enqueue),
                                        enabled = playable.isNotEmpty(),
                                        onClick = { playable.forEach { controller?.enqueue(it) } }
                                    )

                                    PlaylistDownloadIcon(items = playable)

                                    // Guardar en la biblioteca: importa la playlist remota a una local (con
                                    // todos sus temas) para reabrirla desde Home. Toggle: si ya está, la quita.
                                    HeaderIconButton(
                                        icon = if (savedPlaylist == null) Res.drawable.bookmark_outline
                                        else Res.drawable.bookmark,
                                        color = colorPalette.accent,
                                        enabled = playable.isNotEmpty(),
                                        onClick = {
                                            val existing = savedPlaylist
                                            if (existing != null) {
                                                Database.delete(existing)
                                            } else {
                                                Database.savePlaylist(
                                                    name = page?.title?.takeIf { it.isNotBlank() } ?: "Playlist",
                                                    browseId = browseId,
                                                    thumbnail = page?.thumbnail?.url,
                                                    songs = playable.map { p ->
                                                        Song(
                                                            id = p.id,
                                                            title = p.title ?: "",
                                                            artistsText = p.artist,
                                                            durationText = p.durationText,
                                                            thumbnailUrl = p.artworkUrl,
                                                            explicit = p.explicit
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    )

                                    HeaderIconButton(
                                        icon = Res.drawable.share_social,
                                        color = colorPalette.text,
                                        onClick = {
                                            openInBrowser(
                                                page?.url
                                                    ?: "https://music.youtube.com/playlist?list=${browseId.removePrefix("VL")}"
                                            )
                                        }
                                    )
                                }

                                // En vertical, la carátula va aquí (cabecera); en horizontal, a la izquierda.
                                if (!isLandscape) thumbnailContent()

                                if (failed) LoadError(onRetry = { attempt++ })
                                else PlaylistInfo(playlist = page)
                            }
                        }

                        // Playlist: sin numeración (el original no numera las canciones de una playlist).
                        itemsIndexed(songs) { _, song ->
                            SongItem(
                                song = song,
                                thumbnailSize = Dimensions.thumbnails.song,
                                isPlaying = playing && currentId == song.key,
                                modifier = Modifier.clickable {
                                    val targetId = song.info?.endpoint?.videoId
                                    val idx = playable.indexOfFirst { it.id == targetId }
                                    if (idx >= 0) controller?.forcePlayAtIndex(playable, idx)
                                }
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
