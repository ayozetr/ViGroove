package app.vigroove.android.ui.screens.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderPlaceholder
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.components.themed.TextPlaceholder
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.android.ui.items.ArtistItem
import app.vigroove.android.ui.items.PlaylistItem
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.error_message
import app.vigroove.composeapp.generated.resources.mood
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.requests.BrowseResult
import app.vigroove.providers.innertube.requests.browse
import com.valentinilk.shimmer.shimmer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/**
 * Cuando un género no trae su propio `browseId`, YouTube espera este, y los `params` del mood son los
 * que deciden qué se devuelve. Además hace de centinela: los hijos con esta misma clave son el propio
 * género repetido dentro de sus secciones, y se descartan.
 */
private const val DEFAULT_BROWSE_ID = "FEmusic_moods_and_genres_category"

private val MOOD_TABS = listOf(HomeTab(Res.string.mood, Res.drawable.disc))

/**
 * Pantalla de un género/mood de Discover: secciones (novedades, playlists, artistas…) en filas
 * horizontales. Port de `MoodScreen` + `MoodList` del original, colapsados en uno: en escritorio el
 * `Scaffold` de una sola pestaña es el rail de navegación con la flecha de volver.
 */
@Composable
fun MoodScreenDesktop(
    mood: Innertube.Mood.Item,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit
) {
    val (colorPalette) = LocalAppearance.current

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onBack,
            tabIndex = 0,
            onTabIndexChange = {},
            tabs = MOOD_TABS
        )
        Box(modifier = Modifier.fillMaxSize()) {
            MoodList(
                mood = mood,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = onPlaylistClick
            )
        }
    }
}

@Composable
private fun MoodList(
    mood: Innertube.Mood.Item,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) = Column(modifier = modifier) {
    val (colorPalette, typography) = LocalAppearance.current

    val browseId = mood.endpoint.browseId ?: DEFAULT_BROWSE_ID
    var moodPage by remember(browseId, mood.endpoint.params) {
        mutableStateOf<Result<BrowseResult>?>(null)
    }

    LaunchedEffect(browseId, mood.endpoint.params) {
        if (moodPage?.isSuccess == true) return@LaunchedEffect
        moodPage = withContext(Dispatchers.IO) {
            Innertube.browse(BrowseBody(browseId = browseId, params = mood.endpoint.params))
        }
    }

    val lazyListState = rememberLazyListState()

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)

    moodPage?.getOrNull()?.let { moodResult ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .background(colorPalette.background0)
                .fillMaxSize()
        ) {
            item(key = "header", contentType = 0) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Header(title = mood.title)
                }
            }

            moodResult.items.forEach { section ->
                item {
                    BasicText(
                        text = section.title.orEmpty(),
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )
                }
                item {
                    LazyRow {
                        items(items = section.items, key = { it.key }) { childItem ->
                            if (childItem.key == DEFAULT_BROWSE_ID) return@items

                            when (childItem) {
                                is Innertube.AlbumItem -> AlbumItem(
                                    album = childItem,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    alternative = true,
                                    modifier = Modifier.clickable {
                                        childItem.info?.endpoint?.browseId?.let(onAlbumClick)
                                    }
                                )

                                is Innertube.ArtistItem -> ArtistItem(
                                    artist = childItem,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    alternative = true,
                                    modifier = Modifier.clickable {
                                        childItem.info?.endpoint?.browseId?.let(onArtistClick)
                                    }
                                )

                                is Innertube.PlaylistItem -> PlaylistItem(
                                    playlist = childItem,
                                    thumbnailSize = Dimensions.thumbnails.album,
                                    alternative = true,
                                    modifier = Modifier.clickable {
                                        childItem.info?.endpoint?.browseId?.let(onPlaylistClick)
                                    }
                                )

                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    } ?: moodPage?.exceptionOrNull()?.let {
        BasicText(
            text = stringResource(Res.string.error_message),
            style = typography.s.secondary.center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(all = 16.dp)
        )
    } ?: ShimmerHost {
        HeaderPlaceholder(modifier = Modifier.shimmer())
        repeat(4) {
            TextPlaceholder(modifier = sectionTextModifier)
            Row {
                repeat(6) {
                    AlbumItemPlaceholder(
                        thumbnailSize = Dimensions.thumbnails.album,
                        alternative = true
                    )
                }
            }
        }
    }
}
