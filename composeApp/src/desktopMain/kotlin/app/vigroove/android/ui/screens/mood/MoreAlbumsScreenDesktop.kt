package app.vigroove.android.ui.screens.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderPlaceholder
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.new_released_albums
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

private const val DEFAULT_BROWSE_ID = "FEmusic_new_releases_albums"

private val MORE_ALBUMS_TABS = listOf(HomeTab(Res.string.new_released_albums, Res.drawable.disc))

/**
 * Rejilla con TODAS las novedades. Es el destino del botón "More" de la fila de novedades de Discover
 * (que solo enseña una muestra). Port de `MoreAlbumsScreen` + `MoreAlbumsList`.
 */
@Composable
fun MoreAlbumsScreenDesktop(
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit
) {
    val (colorPalette) = LocalAppearance.current

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onBack,
            tabIndex = 0,
            onTabIndexChange = {},
            tabs = MORE_ALBUMS_TABS
        )
        Box(modifier = Modifier.fillMaxSize()) {
            MoreAlbumsList(onAlbumClick = onAlbumClick)
        }
    }
}

@Composable
private fun MoreAlbumsList(
    onAlbumClick: (browseId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette) = LocalAppearance.current

    var albumsPage by remember { mutableStateOf<BrowseResult?>(null) }
    // Las novedades vienen en una única sección; el resto de la respuesta no aplica aquí.
    val data by remember {
        derivedStateOf {
            albumsPage
                ?.items
                ?.firstOrNull()
                ?.items
                ?.filterIsInstance<Innertube.AlbumItem>()
        }
    }

    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        failed = false
        albumsPage = withContext(Dispatchers.IO) {
            Innertube.browse(BrowseBody(browseId = DEFAULT_BROWSE_ID))?.getOrNull()
        }
        failed = albumsPage == null
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(Dimensions.thumbnails.album + Dimensions.items.horizontalPadding),
        modifier = modifier
            .background(colorPalette.background0)
            .fillMaxSize()
    ) {
        item(key = "header", contentType = 0, span = { GridItemSpan(maxLineSpan) }) {
            if (albumsPage == null && !failed) HeaderPlaceholder(modifier = Modifier.shimmer())
            else Header(title = stringResource(Res.string.new_released_albums))
        }

        data?.let { page ->
            itemsIndexed(
                items = page,
                key = { i, item -> "item:$i,${item.key}" }
            ) { _, album ->
                BoxWithConstraints {
                    AlbumItem(
                        album = album,
                        thumbnailSize = maxWidth - Dimensions.items.horizontalPadding * 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAlbumClick(album.key) },
                        alternative = true
                    )
                }
            }
        }

        if (failed) item(key = "error", contentType = 0, span = { GridItemSpan(maxLineSpan) }) {
            LoadError(onRetry = { attempt++ })
        } else if (albumsPage == null) item(key = "loading", contentType = 0, span = { GridItemSpan(maxLineSpan) }) {
            ShimmerHost(modifier = Modifier.fillMaxWidth()) {
                repeat(16) {
                    AlbumItemPlaceholder(thumbnailSize = Dimensions.thumbnails.album)
                }
            }
        }
    }
}
