package app.vigroove.android.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection.Companion.Down
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection.Companion.Up
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.HeaderSearchButton
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.Menu
import app.vigroove.android.ui.components.themed.MenuEntry
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.components.themed.OrderIconButton
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.SortIconButton
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.ui.components.themed.flip
import app.vigroove.android.ui.components.themed.matchesFilter
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.ArtistItem
import app.vigroove.android.ui.items.PlaylistItem
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.utils.align
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.add
import app.vigroove.composeapp.generated.resources.airplane
import app.vigroove.composeapp.generated.resources.albums
import app.vigroove.composeapp.generated.resources.arrow_up
import app.vigroove.composeapp.generated.resources.artists
import app.vigroove.composeapp.generated.resources.calendar
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.discover
import app.vigroove.composeapp.generated.resources.download
import app.vigroove.composeapp.generated.resources.enter_playlist_name_prompt
import app.vigroove.composeapp.generated.resources.favorites
import app.vigroove.composeapp.generated.resources.format_my_top_playlist
import app.vigroove.composeapp.generated.resources.globe
import app.vigroove.composeapp.generated.resources.heart
import app.vigroove.composeapp.generated.resources.history
import app.vigroove.composeapp.generated.resources.library
import app.vigroove.composeapp.generated.resources.local
import app.vigroove.composeapp.generated.resources.medical
import app.vigroove.composeapp.generated.resources.musical_notes
import app.vigroove.composeapp.generated.resources.new_playlist
import app.vigroove.composeapp.generated.resources.no_quick_picks
import app.vigroove.composeapp.generated.resources.offline
import app.vigroove.composeapp.generated.resources.person
import app.vigroove.composeapp.generated.resources.playlist
import app.vigroove.composeapp.generated.resources.playlists
import app.vigroove.composeapp.generated.resources.quick_picks
import app.vigroove.composeapp.generated.resources.radio
import app.vigroove.composeapp.generated.resources.retry
import app.vigroove.composeapp.generated.resources.search
import app.vigroove.composeapp.generated.resources.settings
import app.vigroove.composeapp.generated.resources.songs
import app.vigroove.composeapp.generated.resources.sparkles
import app.vigroove.composeapp.generated.resources.star
import app.vigroove.composeapp.generated.resources.sync
import app.vigroove.composeapp.generated.resources.text
import app.vigroove.composeapp.generated.resources.time
import app.vigroove.composeapp.generated.resources.trending
import app.vigroove.core.data.enums.AlbumSortBy
import app.vigroove.core.data.enums.ArtistSortBy
import app.vigroove.core.data.enums.BuiltInPlaylist
import app.vigroove.core.data.enums.PlaylistSortBy
import app.vigroove.core.data.enums.SongSortBy
import app.vigroove.core.data.enums.SortOrder
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.favoritesIcon
import app.vigroove.desktop.data.DataPreferences
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.LibraryPreferences
import app.vigroove.desktop.data.LocalLibraryScanner
import app.vigroove.desktop.data.chooseMusicFolder
import app.vigroove.nav.Destination
import app.vigroove.nav.LocalNavigator
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.playingSong
import app.vigroove.player.toPlayable
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.NextBody
import app.vigroove.providers.innertube.requests.relatedPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val HOME_TABS = listOf(
    HomeTab(Res.string.quick_picks, Res.drawable.sparkles),
    HomeTab(Res.string.discover, Res.drawable.globe),
    HomeTab(Res.string.songs, Res.drawable.musical_notes),
    HomeTab(Res.string.playlists, Res.drawable.playlist),
    HomeTab(Res.string.artists, Res.drawable.person),
    HomeTab(Res.string.albums, Res.drawable.disc),
    HomeTab(Res.string.local, Res.drawable.download),
    HomeTab(Res.string.radio, Res.drawable.radio)
)

@Composable
fun HomeScreenDesktop() {
    val navigator = LocalNavigator.current
    val tabIndex = app.vigroove.desktop.data.UIStatePreferences.homeScreenTabIndex // persistida
    val (colorPalette) = LocalAppearance.current

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.settings,
            onTopIconClick = { navigator.push(Destination.Settings) },
            tabIndex = tabIndex,
            onTabIndexChange = { app.vigroove.desktop.data.UIStatePreferences.homeScreenTabIndex = it },
            tabs = HOME_TABS
        )
        AnimatedContent(
            targetState = tabIndex,
            transitionSpec = {
                val dir = if (targetState > initialState) Up else Down
                val spec = spring<IntOffset>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
                ContentTransform(
                    targetContentEnter = slideIntoContainer(dir, spec),
                    initialContentExit = slideOutOfContainer(dir, spec),
                    sizeTransform = null
                )
            },
            label = "homeTabs"
        ) { tab ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> QuickPicksTab()

                    1 -> HomeDiscovery(
                        onMoodClick = { navigator.push(Destination.Mood(it)) },
                        onNewReleaseAlbumClick = { navigator.push(Destination.Album(it)) },
                        onSearchClick = { navigator.push(Destination.Search()) },
                        onMoreMoodsClick = { navigator.push(Destination.MoreMoods) },
                        onMoreAlbumsClick = { navigator.push(Destination.MoreAlbums) },
                        onPlaylistClick = { navigator.push(Destination.Playlist(it)) }
                    )

                    2 -> SongsTab()

                    3 -> PlaylistsTab()

                    4 -> ArtistsTab()

                    5 -> AlbumsTab()

                    6 -> LocalSongsTab()

                    7 -> HomeRadio()
                }
                // FAB de búsqueda en todas las pestañas (Discovery ya trae el suyo dentro).
                // Radio queda fuera: sus emisoras no se buscan en YouTube, y ya tiene su propio FAB.
                if (tab != 1 && tab != 7) {
                    FloatingActionsContainerWithScrollToTop(
                        icon = Res.drawable.search,
                        onClick = {
                            // Abre la búsqueda en la pestaña de resultados que corresponde a la de Home.
                            app.vigroove.desktop.data.UIStatePreferences.searchResultsTabIndex = when (tab) {
                                3 -> 4  // Playlists de Home -> Playlists de resultados
                                4 -> 2  // Artists -> Artists
                                5 -> 1  // Albums -> Albums
                                else -> 0 // Songs / Quick picks / Local -> Songs
                            }
                            navigator.push(Destination.Search())
                        }
                    )
                }
            }
        }
    }
}

/* ------------------------------ Songs ------------------------------ */

@Composable
private fun SongsTab() {
    val controller = LocalPlayerController.current
    val menuState = LocalMenuState.current
    var sortBy by remember { mutableStateOf(SongSortBy.DateAdded) }
    var order by remember { mutableStateOf(SortOrder.Descending) }
    val allSongs by remember(sortBy, order) { Database.songs(sortBy, order) }.collectAsState(initial = emptyList())
    val (colorPalette) = LocalAppearance.current
    val (currentId, playing) = playingSong()
    // Filtro en vivo de la lupa: `null` = cerrada, "" = abierta y sin escribir todavía.
    var filter by remember { mutableStateOf<String?>(null) }
    val songs = remember(allSongs, filter) {
        allSongs.filter { matchesFilter(filter, it.title, it.artistsText) }
    }

    Column(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Header(
            title = stringResource(Res.string.songs),
            actionsContent = {
                HeaderSearchButton(query = filter, onQueryChange = { filter = it })
                SortIconButton(
                    Res.drawable.trending,
                    sortBy == SongSortBy.PlayTime,
                    onClick = { sortBy = SongSortBy.PlayTime }
                )
                SortIconButton(
                    Res.drawable.text,
                    sortBy == SongSortBy.Title,
                    onClick = { sortBy = SongSortBy.Title }
                )
                SortIconButton(
                    Res.drawable.time,
                    sortBy == SongSortBy.DateAdded,
                    onClick = { sortBy = SongSortBy.DateAdded }
                )
                OrderIconButton(
                    order,
                    onClick = { order = order.flip() }
                )
            }
        )
        if (songs.isEmpty()) EmptyTab(
            if (allSongs.isEmpty()) "Nothing here yet" else "Nothing matches that filter"
        )
        else LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                SongItem(
                    thumbnailUrl = song.thumbnailUrl,
                    title = song.title,
                    authors = song.artistsText,
                    duration = song.durationText,
                    explicit = song.explicit,
                    thumbnailSize = Dimensions.thumbnails.song,
                    isPlaying = playing && currentId == song.id,
                    onRightClick = { menuState.display { MediaItemMenu(song.toPlayable(), menuState::hide) } },
                    modifier = Modifier.clickable { controller?.forcePlayAtIndex(songs.map { it.toPlayable() }, index) }
                )
            }
        }
    }
}

/* ------------------------------ Local ------------------------------ */

@Composable
private fun LocalSongsTab() {
    val controller = LocalPlayerController.current
    val menuState = LocalMenuState.current
    var sortBy by remember { mutableStateOf(SongSortBy.Title) }
    var order by remember { mutableStateOf(SortOrder.Ascending) }
    val folder = LibraryPreferences.localMusicFolder
    val songs by remember(sortBy, order) { Database.songs(sortBy, order, isLocal = true) }
        .collectAsState(initial = emptyList())
    val (colorPalette) = LocalAppearance.current
    val (currentId, playing) = playingSong()
    var filter by remember { mutableStateOf<String?>(null) }
    val playableSongs = songs.filter { it.durationText != "0:00" }
    val visible = remember(playableSongs, filter) {
        playableSongs.filter { matchesFilter(filter, it.title, it.artistsText) }
    }

    LaunchedEffect(folder) { if (folder.isNotBlank()) LocalLibraryScanner.scan(folder) }

    Column(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Header(
            title = stringResource(Res.string.local),
            actionsContent = {
                HeaderIconButton(
                    icon = Res.drawable.library,
                    color = colorPalette.text,
                    onClick = { chooseMusicFolder { LibraryPreferences.localMusicFolder = it } }
                )
                // Re-escanear la carpeta a mano: la pestaña ya se sincroniza al abrirla, pero esto sirve
                // para recoger cambios hechos mientras la tienes delante.
                HeaderIconButton(
                    icon = Res.drawable.sync,
                    color = colorPalette.text,
                    enabled = folder.isNotBlank(),
                    onClick = { LocalLibraryScanner.scan(folder) }
                )
                HeaderSearchButton(query = filter, onQueryChange = { filter = it })
                SortIconButton(
                    Res.drawable.text,
                    sortBy == SongSortBy.Title,
                    onClick = { sortBy = SongSortBy.Title }
                )
                SortIconButton(
                    Res.drawable.time,
                    sortBy == SongSortBy.DateAdded,
                    onClick = { sortBy = SongSortBy.DateAdded }
                )
                OrderIconButton(
                    order,
                    onClick = { order = order.flip() }
                )
            }
        )
        when {
            folder.isBlank() -> EmptyTab("Pick your music folder with the library icon (top right)")

            visible.isEmpty() && playableSongs.isNotEmpty() -> EmptyTab("Nothing matches that filter")

            visible.isEmpty() -> EmptyTab("No songs found in\n$folder")

            else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                itemsIndexed(visible, key = { _, s -> s.id }) { index, song ->
                    SongItem(
                        thumbnailUrl = song.thumbnailUrl,
                        title = song.title,
                        authors = song.artistsText,
                        duration = song.durationText,
                        explicit = song.explicit,
                        thumbnailSize = Dimensions.thumbnails.song,
                        isPlaying = playing && currentId == song.id,
                        onRightClick = { menuState.display { MediaItemMenu(song.toPlayable(), menuState::hide) } },
                        modifier = Modifier.clickable {
                            controller?.forcePlayAtIndex(visible.map { it.toPlayable() }, index)
                        }
                    )
                }
            }
        }
    }
}

/* ------------------------------ Albums ------------------------------ */

@Composable
private fun AlbumsTab() {
    val navigator = LocalNavigator.current
    var sortBy by remember { mutableStateOf(AlbumSortBy.DateAdded) }
    var order by remember { mutableStateOf(SortOrder.Descending) }
    val albums by remember(sortBy, order) { Database.albums(sortBy, order) }.collectAsState(initial = emptyList())
    val (colorPalette) = LocalAppearance.current

    Column(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Header(
            title = stringResource(Res.string.albums),
            actionsContent = {
                SortIconButton(
                    Res.drawable.calendar,
                    sortBy == AlbumSortBy.Year,
                    onClick = { sortBy = AlbumSortBy.Year }
                )
                SortIconButton(
                    Res.drawable.text,
                    sortBy == AlbumSortBy.Title,
                    onClick = { sortBy = AlbumSortBy.Title }
                )
                SortIconButton(
                    Res.drawable.time,
                    sortBy == AlbumSortBy.DateAdded,
                    onClick = { sortBy = AlbumSortBy.DateAdded }
                )
                OrderIconButton(
                    order,
                    onClick = { order = order.flip() }
                )
            }
        )
        if (albums.isEmpty()) EmptyTab("No albums in your library yet")
        else LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            itemsIndexed(albums, key = { _, a -> a.id }) { _, album ->
                AlbumItem(
                    thumbnailUrl = album.thumbnailUrl,
                    title = album.title,
                    authors = album.authorsText,
                    year = album.year,
                    thumbnailSize = Dimensions.thumbnails.album,
                    alternative = false,
                    modifier = Modifier.clickable { navigator.push(Destination.Album(album.id)) }
                )
            }
        }
    }
}

/* ------------------------------ Artists ------------------------------ */

@Composable
private fun ArtistsTab() {
    val navigator = LocalNavigator.current
    var sortBy by remember { mutableStateOf(ArtistSortBy.DateAdded) }
    var order by remember { mutableStateOf(SortOrder.Descending) }
    val artists by remember(sortBy, order) { Database.artists(sortBy, order) }.collectAsState(initial = emptyList())
    val (colorPalette) = LocalAppearance.current

    Column(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Header(
            title = stringResource(Res.string.artists),
            actionsContent = {
                SortIconButton(
                    Res.drawable.text,
                    sortBy == ArtistSortBy.Name,
                    onClick = { sortBy = ArtistSortBy.Name }
                )
                SortIconButton(
                    Res.drawable.time,
                    sortBy == ArtistSortBy.DateAdded,
                    onClick = { sortBy = ArtistSortBy.DateAdded }
                )
                OrderIconButton(
                    order,
                    onClick = { order = order.flip() }
                )
            }
        )
        if (artists.isEmpty()) EmptyTab("No artists in your library yet")
        else LazyVerticalGrid(
            columns = GridCells.Adaptive(Dimensions.thumbnails.song * 2 + 16.dp),
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
        ) {
            items(artists, key = { it.id }) { artist ->
                ArtistItem(
                    thumbnailUrl = artist.thumbnailUrl,
                    name = artist.name,
                    subscribersCount = null,
                    thumbnailSize = Dimensions.thumbnails.song * 2,
                    alternative = true,
                    modifier = Modifier.clickable { navigator.push(Destination.Artist(artist.id)) }
                )
            }
        }
    }
}

/* ------------------------------ Playlists ------------------------------ */

@Composable
private fun PlaylistsTab() {
    val navigator = LocalNavigator.current
    var sortBy by remember { mutableStateOf(PlaylistSortBy.DateAdded) }
    var order by remember { mutableStateOf(SortOrder.Descending) }
    val playlists by remember(sortBy, order) { Database.playlistPreviews(sortBy, order) }.collectAsState(initial = emptyList())
    val (colorPalette) = LocalAppearance.current

    var creating by remember { mutableStateOf(false) }
    if (creating) TextFieldDialog(
        hintText = stringResource(Res.string.enter_playlist_name_prompt),
        onDismiss = { creating = false },
        onAccept = { name -> Database.createPlaylist(name) }
    )

    // Importar una playlist de otra plataforma (solo metadatos; el audio se empareja después).
    var importing by remember { mutableStateOf(false) }
    if (importing) ImportPlaylistDialog(onDismiss = { importing = false })

    val menuState = LocalMenuState.current

    Column(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Header(
            title = stringResource(Res.string.playlists),
            actionsContent = {
                // Un solo "+" que despliega las dos formas de añadir una playlist: un icono suelto de
                // importar no se entendía (parecía "descargar") y pasaba desapercibido entre los de orden.
                HeaderIconButton(
                    icon = Res.drawable.add,
                    color = colorPalette.text,
                    onClick = {
                        menuState.display {
                            Menu {
                                MenuEntry(
                                    icon = Res.drawable.add,
                                    text = stringResource(Res.string.new_playlist),
                                    onClick = { menuState.hide(); creating = true }
                                )
                                MenuEntry(
                                    icon = Res.drawable.download,
                                    text = "Import from another platform",
                                    secondaryText = "Spotify · Deezer · Apple Music · TIDAL · Amazon",
                                    onClick = { menuState.hide(); importing = true }
                                )
                            }
                        }
                    }
                )
                SortIconButton(
                    Res.drawable.medical,
                    sortBy == PlaylistSortBy.SongCount,
                    onClick = { sortBy = PlaylistSortBy.SongCount }
                )
                SortIconButton(
                    Res.drawable.text,
                    sortBy == PlaylistSortBy.Name,
                    onClick = { sortBy = PlaylistSortBy.Name }
                )
                SortIconButton(
                    Res.drawable.time,
                    sortBy == PlaylistSortBy.DateAdded,
                    onClick = { sortBy = PlaylistSortBy.DateAdded }
                )
                OrderIconButton(
                    order,
                    onClick = { order = order.flip() }
                )
            }
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(Dimensions.thumbnails.playlist + 24.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
        ) {
            // Playlists integradas (siempre presentes, al inicio).
            item(key = "favorites") {
                BuiltInPlaylistItem(Res.drawable.heart, stringResource(Res.string.favorites), colorPalette.favoritesIcon) {
                    navigator.push(Destination.BuiltInPlaylist(BuiltInPlaylist.Favorites))
                }
            }
            item(key = "offline") {
                BuiltInPlaylistItem(Res.drawable.airplane, stringResource(Res.string.offline), colorPalette.blue) {
                    navigator.push(Destination.BuiltInPlaylist(BuiltInPlaylist.Offline))
                }
            }
            item(key = "top") {
                BuiltInPlaylistItem(Res.drawable.trending, stringResource(Res.string.format_my_top_playlist, DataPreferences.topListLength.toString()), colorPalette.red) {
                    navigator.push(Destination.BuiltInPlaylist(BuiltInPlaylist.Top))
                }
            }
            item(key = "history") {
                BuiltInPlaylistItem(Res.drawable.history, stringResource(Res.string.history), colorPalette.textDisabled) {
                    navigator.push(Destination.BuiltInPlaylist(BuiltInPlaylist.History))
                }
            }
            // Playlists locales del usuario.
            items(playlists, key = { it.playlist.id }) { preview ->
                // La sobrecarga `PlaylistPreview` decide sola: portada propia si la tiene (las importadas
                // de Spotify/Deezer/… la traen) o mosaico 2×2 con las portadas de sus temas.
                PlaylistItem(
                    playlist = preview,
                    thumbnailSize = Dimensions.thumbnails.playlist,
                    alternative = true,
                    modifier = Modifier.clickable {
                        navigator.push(Destination.LocalPlaylist(preview.playlist.id))
                    }
                )
            }
        }
    }
}

/** Entrada de playlist integrada (Favoritos/Offline/Top/Historial): icono grande + nombre. */
@Composable
private fun BuiltInPlaylistItem(
    icon: DrawableResource,
    name: String,
    tint: Color,
    onClick: () -> Unit
) {
    // Se construye con el MISMO `PlaylistItem` que las playlists de verdad (solo cambia el contenido de
    // la miniatura: un icono en vez de la portada). Así miden EXACTAMENTE igual: antes esto usaba un Box
    // de tamaño fijo y las playlists con portada salían más grandes que las integradas.
    PlaylistItem(
        thumbnailContent = { modifier ->
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(tint),
                    // 24dp FIJOS, como el original (`PlaylistItem.kt`). Antes era `playlist / 2` = 54dp:
                    // más del doble, y encima crecía si se tocaba `Dimensions`.
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        songCount = null,
        name = name,
        channelName = null,
        thumbnailSize = Dimensions.thumbnails.playlist,
        alternative = true,
        modifier = Modifier.clickable(onClick = onClick)
    )
}

/* ------------------------------ Quick picks ------------------------------ */

/** Ancho de cada tema en la rejilla horizontal de Quick Picks. */
private val QUICK_PICK_WIDTH = 320.dp

/** Intentos de pedir las recomendaciones antes de dar la pestaña por fallida. */
private const val RELATED_ATTEMPTS = 3

/** Espera entre intentos, creciente. Un fallo de YouTube suele arreglarse solo en segundos. */
private const val RETRY_DELAY_MS = 1500L

/** Vídeo con el que se siembran las recomendaciones cuando aún no hay nada escuchado. */
private const val SEED_VIDEO_ID = "J7p4bzqLvCw"

/**
 * Con qué tema se piden las recomendaciones en cada intento: los más escuchados ([topIds]) y, al final, uno
 * que siempre las tiene. Hay temas sin relacionados, y con ellos insistir no sirve de nada.
 */
internal fun relatedSeeds(topIds: List<String>): List<String> =
    List(RELATED_ATTEMPTS - 1) { topIds.getOrNull(it) ?: topIds.lastOrNull() ?: SEED_VIDEO_ID } + SEED_VIDEO_ID

@Composable
private fun QuickPicksTab() {
    val controller = LocalPlayerController.current
    val navigator = LocalNavigator.current
    val menuState = LocalMenuState.current
    var related by remember { mutableStateOf<Innertube.RelatedPage?>(null) }
    // El tema más escuchado: siembra las recomendaciones y encabeza la rejilla con una estrella.
    var trending by remember { mutableStateOf<Song?>(null) }
    // Se distingue "todavía cargando" de "no salió": con una sola variable a null, un fallo se veía
    // igual que una carga en curso y la pestaña se quedaba en el esqueleto para siempre.
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        failed = false
        related = null
        val top = Database.trending(RELATED_ATTEMPTS).firstOrNull().orEmpty()
        trending = top.firstOrNull()

        // `relatedPage` devuelve null por dos motivos distintos y ninguno es raro: que la petición falle,
        // y que YouTube conteste sin la pestaña de relacionados (ver el `return@runCatchingCancellable
        // null` de `RelatedPage.kt`). Sin reintento, cualquiera de los dos dejaba la pestaña cargando
        // hasta que el usuario salía y volvía a entrar — que es justo lo que la hacía "arreglarse sola".
        relatedSeeds(top.map { it.id }).forEachIndexed { retry, seed ->
            if (retry > 0) delay(RETRY_DELAY_MS * retry)
            val page = withContext(Dispatchers.Default) {
                Innertube.relatedPage(NextBody(videoId = seed))?.getOrNull()
            }
            if (page != null) {
                related = page
                return@LaunchedEffect
            }
        }
        failed = true
    }

    val (colorPalette, typography) = LocalAppearance.current
    val (currentId, playing) = playingSong()
    val page = related

    LazyColumn(modifier = Modifier.fillMaxSize().background(colorPalette.background0).padding(horizontal = 16.dp)) {
        item { Header(title = stringResource(Res.string.quick_picks)) }

        if (page == null) {
            item {
                if (failed) Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)
                ) {
                    BasicText(
                        text = stringResource(Res.string.no_quick_picks),
                        style = typography.s.secondary.center
                    )
                    Spacer(Modifier.height(12.dp))
                    SecondaryTextButton(
                        text = stringResource(Res.string.retry),
                        onClick = { attempt++ }
                    )
                } else ShimmerHost {
                    // Esqueleto SOLO mientras se está pidiendo de verdad.
                    repeat(4) { SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song) }
                }
            }
            return@LazyColumn
        }

        val songs = page.songs.orEmpty()
        val albums = page.albums.orEmpty()
        val artists = page.artists.orEmpty()
        val playlists = page.playlists.orEmpty()

        // Rejilla horizontal de 4 filas (como el original): cabe mucho más a la vista y se desplaza en
        // horizontal, en vez de una lista vertical larga. Clic → radio (autoplay).
        item {
            LazyHorizontalGrid(
                rows = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxWidth()
                    .height((Dimensions.thumbnails.song + Dimensions.items.verticalPadding * 2) * 4)
            ) {
                trending?.let { song ->
                    item(key = song.id) {
                        SongItem(
                            thumbnailUrl = song.thumbnailUrl,
                            title = song.title,
                            authors = song.artistsText,
                            duration = song.durationText,
                            explicit = song.explicit,
                            thumbnailSize = Dimensions.thumbnails.song,
                            showDuration = false,
                            isPlaying = playing && currentId == song.id,
                            onRightClick = {
                                menuState.display { MediaItemMenu(song.toPlayable(), menuState::hide) }
                            },
                            // Estrella: marca que este es el tema que más escuchas (la semilla).
                            trailingContent = {
                                Image(
                                    painter = painterResource(Res.drawable.star),
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(colorPalette.accent),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier
                                .width(QUICK_PICK_WIDTH)
                                .clickable { controller?.startRadio(song.toPlayable()) }
                        )
                    }
                }

                items(
                    // El más escuchado ya encabeza la rejilla: repetirlo sería una clave duplicada.
                    items = songs.filter { it.key != trending?.id }.distinctBy { it.key },
                    key = Innertube.Item::key
                ) { song ->
                    SongItem(
                        song = song,
                        thumbnailSize = Dimensions.thumbnails.song,
                        showDuration = false,
                        isPlaying = playing && currentId == song.key,
                        modifier = Modifier
                            .width(QUICK_PICK_WIDTH)
                            .clickable { song.toPlayableItem()?.let { controller?.startRadio(it) } }
                    )
                }
            }
        }

        // Carrusel: álbumes relacionados.
        if (albums.isNotEmpty()) {
            item { QuickPickSectionTitle("Related albums") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(albums) { _, album ->
                        AlbumItem(
                            album = album,
                            thumbnailSize = Dimensions.thumbnails.album,
                            alternative = true,
                            modifier = Modifier.clickable {
                                album.info?.endpoint?.browseId?.let { navigator.push(Destination.Album(it)) }
                            }
                        )
                    }
                }
            }
        }

        // Carrusel: artistas similares.
        if (artists.isNotEmpty()) {
            item { QuickPickSectionTitle("Similar artists") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(artists) { _, artist ->
                        ArtistItem(
                            artist = artist,
                            thumbnailSize = Dimensions.thumbnails.song * 2,
                            alternative = true,
                            modifier = Modifier.clickable {
                                artist.info?.endpoint?.browseId?.let { navigator.push(Destination.Artist(it)) }
                            }
                        )
                    }
                }
            }
        }

        // Carrusel: playlists recomendadas.
        if (playlists.isNotEmpty()) {
            item { QuickPickSectionTitle("Recommended playlists") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(playlists) { _, playlist ->
                        PlaylistItem(
                            playlist = playlist,
                            thumbnailSize = Dimensions.thumbnails.playlist,
                            alternative = true,
                            modifier = Modifier.clickable {
                                playlist.info?.endpoint?.browseId?.let { navigator.push(Destination.Playlist(it)) }
                            }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Título de sección de Quick Picks (carruseles). */
@Composable
private fun QuickPickSectionTitle(title: String) {
    val (_, typography) = LocalAppearance.current
    BasicText(
        text = title,
        style = typography.m.semiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
    )
}

/* ------------------------------ Helpers ------------------------------ */

@Composable
private fun EmptyTab(message: String) {
    val (colorPalette, typography) = LocalAppearance.current
    Box(modifier = Modifier.fillMaxSize().background(colorPalette.background0), contentAlignment = Alignment.Center) {
        BasicText(text = message, style = typography.s.secondary.align(TextAlign.Center).copy(color = colorPalette.textSecondary))
    }
}
