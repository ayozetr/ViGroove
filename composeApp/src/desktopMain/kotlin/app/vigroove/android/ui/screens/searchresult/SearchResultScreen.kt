package app.vigroove.android.ui.screens.searchresult

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.android.ui.items.ArtistItem
import app.vigroove.android.ui.items.ArtistItemPlaceholder
import app.vigroove.android.ui.items.PlaylistItem
import app.vigroove.android.ui.items.PlaylistItemPlaceholder
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.ui.items.VideoItem
import app.vigroove.android.ui.items.VideoItemPlaceholder
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.albums
import app.vigroove.composeapp.generated.resources.artists
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.film
import app.vigroove.composeapp.generated.resources.musical_notes
import app.vigroove.composeapp.generated.resources.no_search_results
import app.vigroove.composeapp.generated.resources.person
import app.vigroove.composeapp.generated.resources.playlist
import app.vigroove.composeapp.generated.resources.playlists
import app.vigroove.composeapp.generated.resources.songs
import app.vigroove.composeapp.generated.resources.videos
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.ContinuationBody
import app.vigroove.providers.innertube.models.bodies.SearchBody
import app.vigroove.providers.innertube.requests.searchPage
import app.vigroove.providers.innertube.utils.from
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

private val SEARCH_TABS: List<HomeTab>
    @Composable get() = listOf(
        HomeTab(Res.string.songs, Res.drawable.musical_notes),
        HomeTab(Res.string.albums, Res.drawable.disc),
        HomeTab(Res.string.artists, Res.drawable.person),
        HomeTab(Res.string.videos, Res.drawable.film),
        HomeTab(Res.string.playlists, Res.drawable.playlist)
    )

private fun Innertube.VideoItem.toPlayableItem(): PlayableItem? {
    val videoId = info?.endpoint?.videoId ?: return null
    return PlayableItem(
        id = videoId,
        title = info?.name,
        // Sin separador: los runs de Innertube ya lo traen (ver `PlaylistImporter.toCandidate`). Con ", "
        // los vídeos de varios artistas salían como "A, , B" en la lista de resultados.
        artist = authors?.joinToString("") { it.name.orEmpty() },
        artworkUrl = thumbnail?.size(1200) ?: thumbnail?.url,
        durationText = durationText
    )
}

/** Resultados de búsqueda con 5 pestañas (Songs/Albums/Artists/Videos/Playlists) y paginación. */
@Composable
fun SearchResultScreen(
    query: String,
    onSearchAgain: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    tabIndex: Int = 0,
    onTabIndexChange: (Int) -> Unit = {}
) {
    val colorPalette = LocalAppearance.current.colorPalette
    val controller = LocalPlayerController.current
    val currentItem by remember(controller) {
        controller?.currentItem ?: MutableStateFlow<PlayableItem?>(null)
    }.collectAsState()
    val playing by remember(controller) {
        controller?.isPlaying ?: MutableStateFlow(false)
    }.collectAsState()

    val emptyText = stringResource(Res.string.no_search_results)
    val headerContent: @Composable () -> Unit = { Header(title = query, modifier = Modifier.clickable { onSearchAgain() }) }

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onSearchAgain,
            tabIndex = tabIndex,
            onTabIndexChange = onTabIndexChange,
            tabs = SEARCH_TABS
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when (tabIndex) {
                0 -> ItemsPage(
                    tag = "search/$query/songs",
                    header = headerContent,
                    emptyItemsText = emptyText,
                    provider = { continuation ->
                        if (continuation == null) Innertube.searchPage(
                            body = SearchBody(query = query, params = Innertube.SearchFilter.Song.value),
                            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                        ) else Innertube.searchPage(
                            body = ContinuationBody(continuation = continuation),
                            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                        )
                    },
                    itemContent = { song ->
                        SongItem(
                            song = song,
                            thumbnailSize = Dimensions.thumbnails.song,
                            isPlaying = playing && currentItem?.id == song.key,
                            modifier = Modifier.clickable { song.toPlayableItem()?.let { controller?.startRadio(it) } }
                        )
                    },
                    itemPlaceholderContent = { SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song) }
                )

                1 -> ItemsPage(
                    tag = "search/$query/albums",
                    header = headerContent,
                    emptyItemsText = emptyText,
                    provider = { continuation ->
                        if (continuation == null) Innertube.searchPage(
                            body = SearchBody(query = query, params = Innertube.SearchFilter.Album.value),
                            fromMusicShelfRendererContent = Innertube.AlbumItem::from
                        ) else Innertube.searchPage(
                            body = ContinuationBody(continuation = continuation),
                            fromMusicShelfRendererContent = Innertube.AlbumItem::from
                        )
                    },
                    itemContent = { album ->
                        AlbumItem(
                            album = album,
                            thumbnailSize = Dimensions.thumbnails.album,
                            modifier = Modifier.clickable { album.key?.let(onAlbumClick) }
                        )
                    },
                    itemPlaceholderContent = { AlbumItemPlaceholder(thumbnailSize = Dimensions.thumbnails.album) }
                )

                2 -> ItemsPage(
                    tag = "search/$query/artists",
                    header = headerContent,
                    emptyItemsText = emptyText,
                    provider = { continuation ->
                        if (continuation == null) Innertube.searchPage(
                            body = SearchBody(query = query, params = Innertube.SearchFilter.Artist.value),
                            fromMusicShelfRendererContent = Innertube.ArtistItem::from
                        ) else Innertube.searchPage(
                            body = ContinuationBody(continuation = continuation),
                            fromMusicShelfRendererContent = Innertube.ArtistItem::from
                        )
                    },
                    itemContent = { artist ->
                        ArtistItem(
                            artist = artist,
                            thumbnailSize = 64.dp,
                            modifier = Modifier.clickable { artist.key?.let(onArtistClick) }
                        )
                    },
                    itemPlaceholderContent = { ArtistItemPlaceholder(thumbnailSize = 64.dp) }
                )

                3 -> ItemsPage(
                    tag = "search/$query/videos",
                    header = headerContent,
                    emptyItemsText = emptyText,
                    provider = { continuation ->
                        if (continuation == null) Innertube.searchPage(
                            body = SearchBody(query = query, params = Innertube.SearchFilter.Video.value),
                            fromMusicShelfRendererContent = Innertube.VideoItem::from
                        ) else Innertube.searchPage(
                            body = ContinuationBody(continuation = continuation),
                            fromMusicShelfRendererContent = Innertube.VideoItem::from
                        )
                    },
                    itemContent = { video ->
                        VideoItem(
                            video = video,
                            thumbnailWidth = 128.dp,
                            thumbnailHeight = 72.dp,
                            modifier = Modifier.clickable { video.toPlayableItem()?.let { controller?.startRadio(it) } }
                        )
                    },
                    itemPlaceholderContent = { VideoItemPlaceholder(thumbnailWidth = 128.dp, thumbnailHeight = 72.dp) }
                )

                4 -> ItemsPage(
                    tag = "search/$query/playlists",
                    header = headerContent,
                    emptyItemsText = emptyText,
                    provider = { continuation ->
                        if (continuation == null) Innertube.searchPage(
                            body = SearchBody(query = query, params = Innertube.SearchFilter.CommunityPlaylist.value),
                            fromMusicShelfRendererContent = Innertube.PlaylistItem::from
                        ) else Innertube.searchPage(
                            body = ContinuationBody(continuation = continuation),
                            fromMusicShelfRendererContent = Innertube.PlaylistItem::from
                        )
                    },
                    itemContent = { playlist ->
                        PlaylistItem(
                            playlist = playlist,
                            thumbnailSize = Dimensions.thumbnails.playlist,
                            modifier = Modifier.clickable { playlist.key?.let(onPlaylistClick) }
                        )
                    },
                    itemPlaceholderContent = { PlaylistItemPlaceholder(thumbnailSize = Dimensions.thumbnails.playlist) }
                )
            }
        }
    }
}
