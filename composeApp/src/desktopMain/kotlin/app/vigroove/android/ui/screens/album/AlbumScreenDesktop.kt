package app.vigroove.android.ui.screens.album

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.BackButton
import app.vigroove.android.ui.components.themed.ClickableArtists
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderIconButton
import app.vigroove.android.ui.components.themed.LayoutWithAdaptiveThumbnail
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.ui.components.themed.PlaylistDownloadIcon
import app.vigroove.android.ui.components.themed.PlaylistInfo
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.adaptiveThumbnailContent
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.utils.center
import app.vigroove.android.utils.color
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.openInBrowser
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.bookmark
import app.vigroove.composeapp.generated.resources.bookmark_outline
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.musical_notes
import app.vigroove.composeapp.generated.resources.other_versions
import app.vigroove.composeapp.generated.resources.share_social
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.composeapp.generated.resources.songs
import app.vigroove.core.database.models.Album
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.Database
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.playingSong
import app.vigroove.player.toPlayableItem
import app.vigroove.player.toSong
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.requests.albumPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun AlbumScreenDesktop(
    browseId: String,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit = {}
) {
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val (currentId, playing) = playingSong()

    var page by remember(browseId) { mutableStateOf<Innertube.PlaylistOrAlbumPage?>(null) }
    var failed by remember(browseId) { mutableStateOf(false) }
    var attempt by remember(browseId) { mutableIntStateOf(0) }
    LaunchedEffect(browseId, attempt) {
        failed = false
        page = withContext(Dispatchers.IO) {
            Innertube.albumPage(BrowseBody(browseId = browseId))?.getOrNull()
        }
        failed = page == null
    }

    // Fila persistida del álbum (para el estado de bookmark). Race-free: la UI observa la BD.
    val albumRow by remember(browseId) { Database.album(browseId) }.collectAsState(initial = null)

    val songs = page?.songsPage?.items.orEmpty()
    val otherVersions = page?.otherVersions.orEmpty()
    val playable = remember(songs) { songs.mapNotNull { it.toPlayableItem() } }
    val lazyListState = rememberLazyListState()
    val otherVersionsListState = rememberLazyListState()

    // Pestaña activa: 0 = Canciones, 1 = Otras versiones. El rail solo aparece si hay otras versiones.
    var tab by remember(browseId) { mutableStateOf(0) }

    val thumbnailContent = adaptiveThumbnailContent(url = page?.thumbnail?.size(1200) ?: page?.thumbnail?.url)

    // Cabecera reutilizable (título + acciones), compartida por ambas pestañas como en el original.
    //
    // El título va con los ARTISTAS debajo, clicables. `Navigation.kt` ya pasaba un `onArtistClick`
    // perfectamente cableado y esta pantalla no lo usaba: el parámetro estaba declarado con `= {}` y ahí se
    // quedó, así que desde un álbum no había forma de llegar a su artista.
    val headerContent: @Composable () -> Unit = {
        Header(
            titleContent = {
                Column {
                    BasicText(
                        text = page?.title.orEmpty(),
                        style = typography.xxl.medium,
                        maxLines = 1
                    )
                    page?.authors?.takeIf { it.isNotEmpty() }?.let { authors ->
                        ClickableArtists(authors = authors, onArtistClick = onArtistClick)
                    }
                }
            },
            actionsContent = {
                SecondaryTextButton(
                    text = stringResource(Res.string.enqueue),
                    enabled = playable.isNotEmpty(),
                    onClick = { playable.forEach { controller?.enqueue(it) } }
                )

                PlaylistDownloadIcon(items = playable)

                HeaderIconButton(
                    icon = if (albumRow?.bookmarkedAt == null) Res.drawable.bookmark_outline
                    else Res.drawable.bookmark,
                    color = colorPalette.accent,
                    // `enabled` como el botón de encolar de al lado, que sí lo tenía: sin esto se podía
                    // marcar el álbum ANTES de que Innertube respondiera, guardando una fila con el título,
                    // la portada y los autores a null — un marcador vacío que ya no se rellenaba solo.
                    enabled = page != null,
                    onClick = {
                        Database.upsertAlbum(
                            Album(
                                id = browseId,
                                title = page?.title,
                                description = page?.description,
                                thumbnailUrl = page?.thumbnail?.url,
                                year = page?.year,
                                authorsText = page?.authors
                                    ?.joinToString("") { it.name.orEmpty() },
                                shareUrl = page?.url,
                                timestamp = System.currentTimeMillis(),
                                bookmarkedAt = if (albumRow?.bookmarkedAt == null)
                                    System.currentTimeMillis() else null,
                                otherInfo = page?.otherInfo
                            ),
                            // La tracklist va CON el álbum: es lo que rellena `SongAlbumMap.position`, sin
                            // el cual `albumSongs()` (que filtra por `position IS NOT NULL`) devolvía 0.
                            songs = playable.map { it.toSong() }
                        )
                    }
                )

                HeaderIconButton(
                    icon = Res.drawable.share_social,
                    color = colorPalette.text,
                    onClick = {
                        page?.url?.let { url ->
                            openInBrowser(url)
                        }
                    }
                )
            }
        )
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
                // Rail vertical de pestañas: solo si el álbum tiene otras versiones.
                if (otherVersions.isNotEmpty()) VerticalTabsRail(
                    tabIndex = tab,
                    onTabChange = { tab = it },
                    tabs = listOf(
                        Res.string.songs to Res.drawable.musical_notes,
                        Res.string.other_versions to Res.drawable.disc
                    )
                )

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (tab) {
                        0 -> LayoutWithAdaptiveThumbnail(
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
                                            headerContent()

                                            // En vertical la carátula va aquí; en horizontal, a la izquierda.
                                            if (!isLandscape) thumbnailContent()

                                            if (failed) LoadError(onRetry = { attempt++ })
                                            else PlaylistInfo(playlist = page)
                                        }
                                    }

                                    itemsIndexed(songs) { index, song ->
                                        SongItem(
                                            song = song,
                                            thumbnailSize = Dimensions.thumbnails.song,
                                            index = index,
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
                                    onClick = {
                                        if (playable.isNotEmpty()) controller?.forcePlayAtIndex(playable.shuffled(), 0)
                                    }
                                )
                            }
                        }

                        else -> LazyColumn(
                            state = otherVersionsListState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item { headerContent() }

                            items(otherVersions) { album ->
                                AlbumItem(
                                    album = album,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    modifier = Modifier.clickable {
                                        album.info?.endpoint?.browseId?.let(onAlbumClick)
                                    }
                                )
                            }

                            item { Spacer(Modifier.height(96.dp)) }
                        }
                    }
                }
            }
        }
    }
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
