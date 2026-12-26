package app.vigroove.android.ui.screens.artist

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.BackButton
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.Attribution
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.ui.screens.searchresult.ItemsPage
import app.vigroove.android.utils.center
import app.vigroove.android.utils.color
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.openInBrowser
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.albums
import app.vigroove.composeapp.generated.resources.artist_has_no_albums
import app.vigroove.composeapp.generated.resources.artist_has_no_singles
import app.vigroove.composeapp.generated.resources.bookmark
import app.vigroove.composeapp.generated.resources.bookmark_outline
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.format_subscribers
import app.vigroove.composeapp.generated.resources.library
import app.vigroove.composeapp.generated.resources.musical_notes
import app.vigroove.composeapp.generated.resources.overview
import app.vigroove.composeapp.generated.resources.radio
import app.vigroove.composeapp.generated.resources.share_social
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.composeapp.generated.resources.singles
import app.vigroove.composeapp.generated.resources.songs
import app.vigroove.composeapp.generated.resources.sparkles
import app.vigroove.core.database.models.Artist
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.Database
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.playingSong
import app.vigroove.player.toPlayable
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.models.bodies.ContinuationBody
import app.vigroove.providers.innertube.models.bodies.NextBody
import app.vigroove.providers.innertube.requests.artistPage
import app.vigroove.providers.innertube.requests.itemsPage
import app.vigroove.providers.innertube.requests.nextPage
import app.vigroove.providers.innertube.utils.from
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun ArtistScreenDesktop(
    browseId: String,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val (currentId, playing) = playingSong()

    var page by remember(browseId) { mutableStateOf<Innertube.ArtistPage?>(null) }
    var failed by remember(browseId) { mutableStateOf(false) }
    var attempt by remember(browseId) { mutableIntStateOf(0) }
    LaunchedEffect(browseId, attempt) {
        failed = false
        page = withContext(Dispatchers.IO) {
            Innertube.artistPage(BrowseBody(browseId = browseId))?.getOrNull()
        }
        failed = page == null
    }

    // Fila persistida del artista (para el estado de bookmark). Race-free: la UI observa la BD.
    val artistRow by remember(browseId) { Database.artist(browseId) }.collectAsState(initial = null)

    val songs = page?.songs.orEmpty()
    val albums = page?.albums.orEmpty()

    // Lo que YA tienes de este artista en tu biblioteca. `artistSongs()` existía en el DAO desde el
    // principio y no lo llamaba nadie: la consulta estaba escrita y sin exponer. Sale de la BD, así que
    // aparece aunque Innertube no responda y sin depender de la conexión.
    val menuState = LocalMenuState.current
    val librarySongs by remember(browseId) { Database.artistSongs(browseId) }
        .collectAsState(initial = emptyList())
    val singles = page?.singles.orEmpty()
    val playable = remember(songs) { songs.mapNotNull { it.toPlayableItem() } }

    // Estado de scroll de la pestaña Resumen (las paginadas gestionan el suyo dentro de ItemsPage).
    val overviewListState = rememberLazyListState()

    // Pestaña activa: 0 = Resumen, 1 = Canciones, 2 = Álbumes, 3 = Sencillos.
    var tab by remember(browseId) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun playSong(song: Innertube.SongItem) {
        val targetId = song.info?.endpoint?.videoId
        val idx = playable.indexOfFirst { it.id == targetId }
        if (idx >= 0) controller?.forcePlayAtIndex(playable, idx)
    }

    /**
     * Reproduce la cola REAL de YouTube Music del endpoint del artista (radio o shuffle). Antes se tiraba
     * del primer tema del adelanto, que no es lo mismo: la radio del artista mezcla su catálogo entero.
     * Si el endpoint no está o falla, cae en la radio a partir del primer tema (comportamiento anterior).
     */
    fun playFromEndpoint(endpoint: NavigationEndpoint.Endpoint.Watch?) {
        val videoId = endpoint?.videoId
        if (videoId == null) {
            playable.firstOrNull()?.let { controller?.startRadio(it) }
            return
        }
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    Innertube.nextPage(
                        NextBody(
                            videoId = videoId,
                            playlistId = endpoint.playlistId,
                            params = endpoint.params,
                            playlistSetVideoId = endpoint.playlistSetVideoId
                        )
                    )?.getOrNull()?.itemsPage?.items
                }.getOrNull()
            }?.mapNotNull { it.toPlayableItem() }.orEmpty()
            if (items.isNotEmpty()) controller?.forcePlayAtIndex(items, 0)
            else playable.firstOrNull()?.let { controller?.startRadio(it) }
        }
    }

    // Cabecera reutilizable (nombre + acciones), compartida por todas las pestañas como en el original.
    val headerContent: @Composable () -> Unit = {
        Header(title = page?.name.orEmpty()) {
            SecondaryTextButton(
                text = stringResource(Res.string.shuffle),
                enabled = page != null,
                // Mezcla REAL del artista (su shuffleEndpoint), no solo barajar el adelanto de 10 temas.
                onClick = { playFromEndpoint(page?.shuffleEndpoint) }
            )

            page?.subscribersCountText?.let { subscribers ->
                BasicText(
                    text = stringResource(Res.string.format_subscribers, subscribers),
                    style = typography.xxs.medium
                )
            }

            HeaderIconButton(
                icon = if (artistRow?.bookmarkedAt == null) Res.drawable.bookmark_outline
                else Res.drawable.bookmark,
                color = colorPalette.accent,
                // Mismo guard que en la pantalla de álbum: sin él se podía marcar el artista antes de que
                // Innertube respondiera, guardando una fila con nombre y foto a null que ya no se rellena.
                enabled = page != null,
                onClick = {
                    Database.upsertArtist(
                        Artist(
                            id = browseId,
                            name = page?.name,
                            thumbnailUrl = page?.thumbnail?.url,
                            timestamp = System.currentTimeMillis(),
                            bookmarkedAt = if (artistRow?.bookmarkedAt == null)
                                System.currentTimeMillis() else null
                        )
                    )
                }
            )

            HeaderIconButton(
                icon = Res.drawable.share_social,
                color = colorPalette.text,
                onClick = { openInBrowser("https://music.youtube.com/channel/$browseId") }
            )
        }
    }

    // Miniatura circular centrada (usada por la pestaña Resumen).
    val thumbnailContent: @Composable () -> Unit = {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
        ) {
            AsyncImage(
                model = page?.thumbnail?.size(1200) ?: page?.thumbnail?.url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(200.dp)
                    .clip(CircleShape)
                    .background(colorPalette.background2)
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackButton(onBack = onBack)
            }

            Row(modifier = Modifier.fillMaxSize()) {
                VerticalTabsRail(
                    tabIndex = tab,
                    onTabChange = { tab = it },
                    tabs = listOf(
                        Res.string.overview to Res.drawable.sparkles,
                        Res.string.songs to Res.drawable.musical_notes,
                        Res.string.albums to Res.drawable.disc,
                        Res.string.singles to Res.drawable.disc
                    )
                )

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    // Las listas paginadas salen de los endpoints de `page`: sin ella no hay qué pedir.
                    if (tab != 0 && page == null) Column(modifier = Modifier.fillMaxSize()) {
                        headerContent()
                        if (failed) LoadError(onRetry = { attempt++ })
                        else ShimmerHost {
                            repeat(4) { SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song) }
                        }
                    } else when (tab) {
                        // Resumen: cabecera + miniatura + adelanto de canciones + álbumes + sencillos + descripción.
                        0 -> LazyColumn(
                            state = overviewListState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    headerContent()
                                    thumbnailContent()
                                    if (failed) LoadError(onRetry = { attempt++ })
                                }
                            }

                            itemsIndexed(songs.take(5)) { _, song ->
                                SongItem(
                                    song = song,
                                    thumbnailSize = Dimensions.thumbnails.song,
                                    isPlaying = playing && currentId == song.key,
                                    modifier = Modifier.clickable { playSong(song) }
                                )
                            }

                            // Sección "Library": lo que ya tienes de este artista.
                            if (librarySongs.isNotEmpty()) {
                                item { SectionTitle(text = stringResource(Res.string.library)) }

                                itemsIndexed(librarySongs, key = { _, s -> s.id }) { index, song ->
                                    SongItem(
                                        thumbnailUrl = song.thumbnailUrl,
                                        title = song.title,
                                        authors = song.artistsText,
                                        duration = song.durationText,
                                        explicit = song.explicit,
                                        thumbnailSize = Dimensions.thumbnails.song,
                                        isPlaying = playing && currentId == song.id,
                                        onRightClick = {
                                            menuState.display {
                                                MediaItemMenu(song.toPlayable(), menuState::hide)
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            controller?.forcePlayAtIndex(
                                                librarySongs.map { it.toPlayable() },
                                                index
                                            )
                                        }
                                    )
                                }
                            }

                            if (albums.isNotEmpty()) item {
                                SectionTitle(
                                    text = stringResource(Res.string.albums),
                                    onClick = { tab = 2 }
                                )
                                LazyRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                                    items(albums.sortedByDescending { it.year?.toIntOrNull() ?: 0 }) { album ->
                                        AlbumItem(
                                            album = album,
                                            thumbnailSize = Dimensions.thumbnails.album,
                                            alternative = true,
                                            modifier = Modifier.clickable {
                                                album.info?.endpoint?.browseId?.let(onAlbumClick)
                                            }
                                        )
                                    }
                                }
                            }

                            if (singles.isNotEmpty()) item {
                                SectionTitle(
                                    text = stringResource(Res.string.singles),
                                    onClick = { tab = 3 }
                                )
                                LazyRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                                    items(singles.sortedByDescending { it.year?.toIntOrNull() ?: 0 }) { single ->
                                        AlbumItem(
                                            album = single,
                                            thumbnailSize = Dimensions.thumbnails.album,
                                            alternative = true,
                                            modifier = Modifier.clickable {
                                                single.info?.endpoint?.browseId?.let(onAlbumClick)
                                            }
                                        )
                                    }
                                }
                            }

                            // Descripción del artista como Attribution (comillas grandes + texto expandible).
                            page?.description?.let { description ->
                                item {
                                    Attribution(
                                        text = description,
                                        modifier = Modifier.padding(
                                            top = 16.dp, bottom = 16.dp, start = 8.dp, end = 8.dp
                                        )
                                    )
                                }
                            }

                            item { Spacer(Modifier.height(96.dp)) }
                        }

                        // Canciones: lista COMPLETA paginada (carga por continuación al llegar al final; antes solo
                        // mostraba el adelanto ~10).
                        1 -> ItemsPage(
                            tag = "artist/$browseId/songs",
                            header = headerContent,
                            emptyItemsText = "No songs",
                            provider = { continuation ->
                                val p = page
                                if (p == null) null
                                else continuation?.let {
                                    Innertube.itemsPage(
                                        body = ContinuationBody(continuation = continuation),
                                        fromListRenderer = Innertube.SongItem.Companion::from
                                    )
                                } ?: p.songsEndpoint?.takeIf { it.browseId != null }?.let { endpoint ->
                                    Innertube.itemsPage(
                                        body = BrowseBody(browseId = endpoint.browseId!!, params = endpoint.params),
                                        fromListRenderer = Innertube.SongItem.Companion::from
                                    )
                                } ?: Result.success(Innertube.ItemsPage(items = p.songs, continuation = null))
                            },
                            itemContent = { song ->
                                SongItem(
                                    song = song,
                                    thumbnailSize = Dimensions.thumbnails.song,
                                    isPlaying = playing && currentId == song.key,
                                    modifier = Modifier.clickable {
                                        song.toPlayableItem()?.let { controller?.forcePlay(it) }
                                    }
                                )
                            },
                            itemPlaceholderContent = {
                                SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song)
                            }
                        )

                        // Álbumes: lista COMPLETA paginada.
                        2 -> ItemsPage(
                            tag = "artist/$browseId/albums",
                            header = headerContent,
                            emptyItemsText = stringResource(Res.string.artist_has_no_albums),
                            provider = { continuation ->
                                val p = page
                                if (p == null) null
                                else continuation?.let {
                                    Innertube.itemsPage(
                                        body = ContinuationBody(continuation = continuation),
                                        fromTwoRowRenderer = Innertube.AlbumItem.Companion::from
                                    )
                                } ?: p.albumsEndpoint?.takeIf { it.browseId != null }?.let { endpoint ->
                                    Innertube.itemsPage(
                                        body = BrowseBody(browseId = endpoint.browseId!!, params = endpoint.params),
                                        fromTwoRowRenderer = Innertube.AlbumItem.Companion::from
                                    )
                                } ?: Result.success(Innertube.ItemsPage(items = p.albums, continuation = null))
                            },
                            itemContent = { album ->
                                AlbumItem(
                                    album = album,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    modifier = Modifier.clickable {
                                        album.info?.endpoint?.browseId?.let(onAlbumClick)
                                    }
                                )
                            },
                            itemPlaceholderContent = {
                                AlbumItemPlaceholder(thumbnailSize = Dimensions.thumbnails.album)
                            },
                            // YouTube devuelve los álbumes sin orden cronológico fiable → los más nuevos primero.
                            transform = { list -> list.sortedByDescending { it.year?.toIntOrNull() ?: 0 } }
                        )

                        // Sencillos: lista COMPLETA paginada.
                        else -> ItemsPage(
                            tag = "artist/$browseId/singles",
                            header = headerContent,
                            emptyItemsText = stringResource(Res.string.artist_has_no_singles),
                            provider = { continuation ->
                                val p = page
                                if (p == null) null
                                else continuation?.let {
                                    Innertube.itemsPage(
                                        body = ContinuationBody(continuation = continuation),
                                        fromTwoRowRenderer = Innertube.AlbumItem.Companion::from
                                    )
                                } ?: p.singlesEndpoint?.takeIf { it.browseId != null }?.let { endpoint ->
                                    Innertube.itemsPage(
                                        body = BrowseBody(browseId = endpoint.browseId!!, params = endpoint.params),
                                        fromTwoRowRenderer = Innertube.AlbumItem.Companion::from
                                    )
                                } ?: Result.success(Innertube.ItemsPage(items = p.singles, continuation = null))
                            },
                            itemContent = { single ->
                                AlbumItem(
                                    album = single,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    modifier = Modifier.clickable {
                                        single.info?.endpoint?.browseId?.let(onAlbumClick)
                                    }
                                )
                            },
                            itemPlaceholderContent = {
                                AlbumItemPlaceholder(thumbnailSize = Dimensions.thumbnails.album)
                            },
                            // Los sencillos más nuevos primero (el endpoint de YouTube los devuelve desordenados).
                            transform = { list -> list.sortedByDescending { it.year?.toIntOrNull() ?: 0 } }
                        )
                    }
                }
            }
        }

        // FAB de radio solo en Resumen (las pestañas paginadas traen su propio scroll-to-top vía ItemsPage).
        // Radio a partir del primer tema del artista (relacionados de Innertube → cola de autoplay).
        if (tab == 0) FloatingActionsContainerWithScrollToTop(
            lazyListState = overviewListState,
            icon = Res.drawable.radio,
            // Radio REAL del artista (su radioEndpoint), no la de "relacionados del primer tema".
            onClick = { playFromEndpoint(page?.radioEndpoint) }
        )
    }

    // TODO: pestaña "Library" (canciones locales del artista) del original; requiere consultas a la BD
    // aún no portadas a escritorio. Se omite por ahora sin romper el resto de pestañas.
}

/** Título de sección clicable (p. ej. "Álbumes") que salta a la pestaña correspondiente. */
@Composable
private fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    // Opcional: hay secciones (Library) que solo titulan, sin nada a lo que navegar. Sin acción tampoco se
    // hace clicable, para no ofrecer un clic que no lleva a ningún sitio.
    onClick: (() -> Unit)? = null
) {
    val (colorPalette, typography) = LocalAppearance.current
    BasicText(
        text = text,
        style = typography.m.medium.copy(color = colorPalette.text),
        modifier = modifier
            .let { if (onClick == null) it else it.clickable(onClick = onClick) }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/**
 * Rail vertical de pestañas al estilo de ViTune: etiqueta rotada -90° con la activa en `text` y el
 * resto en `textDisabled`, con el icono deslizándose al seleccionar. Versión ligera sin icono superior
 * ni edición de pestañas (el botón de volver ya vive en la barra superior de la pantalla).
 */
@Composable
private fun VerticalTabsRail(
    tabIndex: Int,
    onTabChange: (Int) -> Unit,
    tabs: List<Pair<StringResource, DrawableResource>>,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxHeight()
            .width(Dimensions.navigationRail.width)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp)
    ) {
        val transition = updateTransition(targetState = tabIndex, label = null)

        tabs.forEachIndexed { index, (title, icon) ->
            val iconAlpha by transition.animateFloat(label = "") { if (it == index) 1f else 0f }
            val textColor by transition.animateColor(label = "") {
                if (it == index) colorPalette.text else colorPalette.textDisabled
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(24.dp.roundedShape)
                    .clickable { onTabChange(index) }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier
                        .verticalRotate()
                        .graphicsLayer {
                            alpha = iconAlpha
                            translationX = (1f - iconAlpha) * -48.dp.toPx()
                            rotationZ = -90f
                        }
                        .size(Dimensions.navigationRail.iconOffset * 2)
                )
                BasicText(
                    text = stringResource(title),
                    style = typography.xs.semiBold.center.color(textColor),
                    modifier = Modifier
                        .verticalRotate()
                        .rotate(-90f)
                        .padding(horizontal = 16.dp)
                )
            }
        }
    }
}

/** Intercambia ancho/alto tras la rotación -90° para que la etiqueta ocupe espacio en vertical. */
private fun Modifier.verticalRotate() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = Int.MAX_VALUE))
    layout(placeable.height, placeable.width) {
        placeable.place(
            x = -(placeable.width / 2 - placeable.height / 2),
            y = -(placeable.height / 2 - placeable.width / 2)
        )
    }
}
