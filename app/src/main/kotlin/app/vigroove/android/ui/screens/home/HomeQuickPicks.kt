package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vigroove.android.Database
import app.vigroove.android.LocalPlayerAwareWindowInsets
import app.vigroove.android.LocalPlayerServiceBinder
import app.vigroove.android.R
import app.vigroove.android.models.Song
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.query
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.NonQueuedMediaItemMenu
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.TextPlaceholder
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.android.ui.items.ArtistItem
import app.vigroove.android.ui.items.ArtistItemPlaceholder
import app.vigroove.android.ui.items.PlaylistItem
import app.vigroove.android.ui.items.PlaylistItemPlaceholder
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.ui.screens.Route
import app.vigroove.android.utils.asMediaItem
import app.vigroove.android.utils.center
import app.vigroove.android.utils.forcePlay
import app.vigroove.android.utils.playingSong
import app.vigroove.android.utils.rememberSnapLayoutInfo
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.compose.persist.persist
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint
import app.vigroove.providers.innertube.models.bodies.NextBody
import app.vigroove.providers.innertube.requests.relatedPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalFoundationApi::class)
@Route
@Composable
fun QuickPicks(
    onAlbumClick: (Innertube.AlbumItem) -> Unit,
    onArtistClick: (Innertube.ArtistItem) -> Unit,
    onPlaylistClick: (Innertube.PlaylistItem) -> Unit,
    onSearchClick: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val windowInsets = LocalPlayerAwareWindowInsets.current

    var trending by persist<Song?>("home/trending")

    var relatedPageResult by persist<Result<Innertube.RelatedPage?>?>(tag = "home/relatedPageResult")

    // Contador de reintentos manuales. Hace falta como clave del `LaunchedEffect`: limpiar el resultado no
    // relanzaría nada, porque el efecto solo depende de `quickPicksSource` y su `collect` ya está esperando
    // a que la base de datos emita otra vez —cosa que puede no pasar nunca—.
    var retryKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(relatedPageResult, DataPreferences.shouldCacheQuickPicks) {
        if (DataPreferences.shouldCacheQuickPicks)
            relatedPageResult?.getOrNull()?.let { DataPreferences.cachedQuickPicks = it }
        else DataPreferences.cachedQuickPicks = Innertube.RelatedPage()
    }

    LaunchedEffect(DataPreferences.quickPicksSource, retryKey) {
        if (
            DataPreferences.shouldCacheQuickPicks && !DataPreferences.cachedQuickPicks.let {
                it.albums.isNullOrEmpty() &&
                    it.artists.isNullOrEmpty() &&
                    it.playlists.isNullOrEmpty() &&
                    it.songs.isNullOrEmpty()
            }
        ) relatedPageResult = Result.success(DataPreferences.cachedQuickPicks)

        suspend fun handleSong(song: Song?) {
            // Se vuelve a pedir también cuando lo guardado es un `Result.success(null)`: eso NO es un
            // resultado con contenido ni un error, y la interfaz lo pintaba como "cargando" para siempre.
            // Pasa de verdad: `relatedPage` devuelve null si YouTube contesta sin la pestaña de
            // relacionados (el `return@runCatchingCancellable null` de `RelatedPage.kt`).
            val stale = relatedPageResult?.getOrNull() == null
            if (stale || trending?.id != song?.id) {
                repeat(RELATED_ATTEMPTS) { retry ->
                    // `relatedPage` devuelve null (el Result entero, no su contenido) cuando se cancela la
                    // corrutina. Asignarlo machacaría un resultado bueno y dejaría la pantalla en el
                    // esqueleto, así que solo se guarda lo que sí es un resultado.
                    val result = Innertube.relatedPage(
                        body = NextBody(videoId = (song?.id ?: SEED_VIDEO_ID))
                    )
                    if (result?.getOrNull() != null) {
                        relatedPageResult = result
                        trending = song
                        return
                    }
                    // Un fallo de red sí es un error que enseñar; una respuesta vacía, no. Se guarda para
                    // que al agotar los intentos se vea el mensaje en vez del esqueleto eterno. Si ya hay
                    // contenido en pantalla (la caché), se queda: vale más que un error.
                    if (result?.exceptionOrNull() != null && relatedPageResult?.getOrNull() == null)
                        relatedPageResult = result
                    delay(RETRY_DELAY_MS * (retry + 1))
                }
                // Sin nada tras varios intentos: se deja constancia para que la pantalla lo diga.
                if (relatedPageResult?.getOrNull() == null) relatedPageResult =
                    Result.failure(NoQuickPicksException())
            }
            trending = song
        }

        when (DataPreferences.quickPicksSource) {
            DataPreferences.QuickPicksSource.Trending ->
                Database
                    .trending()
                    .distinctUntilChanged()
                    .collect { handleSong(it.firstOrNull()) }

            DataPreferences.QuickPicksSource.LastInteraction ->
                Database
                    .events()
                    .distinctUntilChanged()
                    .collect { handleSong(it.firstOrNull()?.song) }
        }
    }

    val scrollState = rememberScrollState()
    val quickPicksLazyGridState = rememberLazyGridState()

    val endPaddingValues = windowInsets.only(WindowInsetsSides.End).asPaddingValues()

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)
        .padding(endPaddingValues)

    val (currentMediaId, playing) = playingSong(binder)

    BoxWithConstraints {
        val quickPicksLazyGridItemWidthFactor =
            if (isLandscape && maxWidth * 0.475f >= 320.dp) 0.475f else 0.75f

        val snapLayoutInfoProvider = rememberSnapLayoutInfo(
            lazyGridState = quickPicksLazyGridState,
            positionInLayout = { layoutSize, itemSize ->
                (layoutSize * quickPicksLazyGridItemWidthFactor / 2f - itemSize / 2f)
            }
        )

        val itemInHorizontalGridWidth = maxWidth * quickPicksLazyGridItemWidthFactor

        Column(
            modifier = Modifier
                .background(colorPalette.background0)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    windowInsets
                        .only(WindowInsetsSides.Vertical)
                        .asPaddingValues()
                )
        ) {
            Header(
                title = stringResource(R.string.quick_picks),
                modifier = Modifier.padding(endPaddingValues)
            )

            relatedPageResult?.getOrNull()?.let { related ->
                LazyHorizontalGrid(
                    state = quickPicksLazyGridState,
                    rows = GridCells.Fixed(4),
                    flingBehavior = rememberSnapFlingBehavior(snapLayoutInfoProvider),
                    contentPadding = endPaddingValues,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((Dimensions.thumbnails.song + Dimensions.items.verticalPadding * 2) * 4)
                ) {
                    trending?.let { song ->
                        item {
                            SongItem(
                                modifier = Modifier
                                    .combinedClickable(
                                        onLongClick = {
                                            menuState.display {
                                                NonQueuedMediaItemMenu(
                                                    onDismiss = menuState::hide,
                                                    mediaItem = song.asMediaItem,
                                                    onRemoveFromQuickPicks = {
                                                        query {
                                                            Database.clearEventsFor(song.id)
                                                        }
                                                    }
                                                )
                                            }
                                        },
                                        onClick = {
                                            val mediaItem = song.asMediaItem
                                            binder?.stopRadio()
                                            binder?.player?.forcePlay(mediaItem)
                                            binder?.setupRadio(
                                                NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                                            )
                                        }
                                    )
                                    .animateItem(fadeInSpec = null, fadeOutSpec = null)
                                    .width(itemInHorizontalGridWidth),
                                song = song,
                                thumbnailSize = Dimensions.thumbnails.song,
                                trailingContent = {
                                    Image(
                                        painter = painterResource(R.drawable.star),
                                        contentDescription = null,
                                        colorFilter = ColorFilter.tint(colorPalette.accent),
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                showDuration = false,
                                isPlaying = playing && currentMediaId == song.id
                            )
                        }
                    }

                    items(
                        items = related.songs?.dropLast(if (trending == null) 0 else 1)
                            ?: emptyList(),
                        key = Innertube.SongItem::key
                    ) { song ->
                        SongItem(
                            song = song,
                            thumbnailSize = Dimensions.thumbnails.song,
                            modifier = Modifier
                                .combinedClickable(
                                    onLongClick = {
                                        menuState.display {
                                            NonQueuedMediaItemMenu(
                                                onDismiss = menuState::hide,
                                                mediaItem = song.asMediaItem
                                            )
                                        }
                                    },
                                    onClick = {
                                        val mediaItem = song.asMediaItem
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(mediaItem)
                                        binder?.setupRadio(
                                            NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                                        )
                                    }
                                )
                                .animateItem(fadeInSpec = null, fadeOutSpec = null)
                                .width(itemInHorizontalGridWidth),
                            showDuration = false,
                            isPlaying = playing && currentMediaId == song.key
                        )
                    }
                }

                related.albums?.let { albums ->
                    BasicText(
                        text = stringResource(R.string.related_albums),
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = albums,
                            key = Innertube.AlbumItem::key
                        ) { album ->
                            AlbumItem(
                                album = album,
                                thumbnailSize = Dimensions.thumbnails.album,
                                alternative = true,
                                modifier = Modifier.clickable { onAlbumClick(album) }
                            )
                        }
                    }
                }

                related.artists?.let { artists ->
                    BasicText(
                        text = stringResource(R.string.similar_artists),
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = artists,
                            key = Innertube.ArtistItem::key
                        ) { artist ->
                            ArtistItem(
                                artist = artist,
                                thumbnailSize = Dimensions.thumbnails.artist,
                                alternative = true,
                                modifier = Modifier.clickable { onArtistClick(artist) }
                            )
                        }
                    }
                }

                related.playlists?.let { playlists ->
                    BasicText(
                        text = stringResource(R.string.recommended_playlists),
                        style = typography.m.semiBold,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(top = 24.dp, bottom = 8.dp)
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = playlists,
                            key = Innertube.PlaylistItem::key
                        ) { playlist ->
                            PlaylistItem(
                                playlist = playlist,
                                thumbnailSize = Dimensions.thumbnails.playlist,
                                alternative = true,
                                modifier = Modifier.clickable { onPlaylistClick(playlist) }
                            )
                        }
                    }
                }

                Unit
            } ?: relatedPageResult?.exceptionOrNull()?.let { ex ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(all = 16.dp)
                ) {
                    BasicText(
                        text = stringResource(
                            if (ex is NoQuickPicksException) R.string.no_quick_picks
                            else R.string.error_message
                        ),
                        style = typography.s.secondary.center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    // Reintento a mano: los automáticos se agotan, y sin esto la única salida era salir
                    // de la pestaña y volver a entrar.
                    SecondaryTextButton(
                        text = stringResource(R.string.retry),
                        onClick = {
                            relatedPageResult = null
                            retryKey++
                        }
                    )
                }
            } ?: ShimmerHost {
                repeat(4) {
                    SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song)
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        AlbumItemPlaceholder(
                            thumbnailSize = Dimensions.thumbnails.album,
                            alternative = true
                        )
                    }
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        ArtistItemPlaceholder(
                            thumbnailSize = Dimensions.thumbnails.album,
                            alternative = true
                        )
                    }
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        PlaylistItemPlaceholder(
                            thumbnailSize = Dimensions.thumbnails.album,
                            alternative = true
                        )
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(
            scrollState = scrollState,
            icon = R.drawable.search,
            onClick = onSearchClick
        )
    }
}

/** Intentos automáticos antes de dar por fallidas las recomendaciones. */
private const val RELATED_ATTEMPTS = 3

/** Espera entre intentos, creciente: un tropiezo de YouTube se suele arreglar solo en segundos. */
private const val RETRY_DELAY_MS = 1500L

/** Vídeo con el que se siembran las recomendaciones cuando aún no hay nada escuchado. */
private const val SEED_VIDEO_ID = "J7p4bzqLvCw"

/**
 * YouTube contestó, pero sin recomendaciones.
 *
 * No es un fallo de red, así que no vale reutilizar el mensaje de error genérico; y sobre todo no es un
 * "sigo cargando", que es como se estaba enseñando.
 */
private class NoQuickPicksException : RuntimeException("No related page returned")
