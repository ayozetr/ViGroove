package app.vigroove.android.ui.screens.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.HeaderPlaceholder
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.ui.screens.home.MoodItem
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.globe
import app.vigroove.composeapp.generated.resources.moods_and_genres
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.columnCount
import app.vigroove.core.ui.utils.windowSize
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.requests.BrowseResult
import app.vigroove.providers.innertube.requests.browse
import com.valentinilk.shimmer.shimmer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val DEFAULT_BROWSE_ID = "FEmusic_moods_and_genres"

private val MORE_MOODS_TABS = listOf(HomeTab(Res.string.moods_and_genres, Res.drawable.globe))

/**
 * Catálogo completo de géneros/moods, agrupados por sección. Es el destino del botón "More" que hay
 * junto a los géneros de Discover (que solo enseña una muestra). Port de `MoreMoodsScreen` +
 * `MoreMoodsList`.
 */
@Composable
fun MoreMoodsScreenDesktop(
    onBack: () -> Unit,
    onMoodClick: (Innertube.Mood.Item) -> Unit
) {
    val (colorPalette) = LocalAppearance.current

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onBack,
            tabIndex = 0,
            onTabIndexChange = {},
            tabs = MORE_MOODS_TABS
        )
        Box(modifier = Modifier.fillMaxSize()) {
            MoreMoodsList(onMoodClick = onMoodClick)
        }
    }
}

@Composable
private fun MoreMoodsList(
    onMoodClick: (mood: Innertube.Mood.Item) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = columnCount(windowSize.width, minWidth = 240.dp, min = 2)
) {
    val (colorPalette, typography) = LocalAppearance.current

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)

    var moodsPage by remember { mutableStateOf<BrowseResult?>(null) }
    val data by remember {
        derivedStateOf {
            moodsPage?.items?.map {
                it.title.orEmpty() to it.items.filterIsInstance<Innertube.Mood.Item>()
            }
        }
    }

    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        failed = false
        moodsPage = withContext(Dispatchers.IO) {
            Innertube.browse(BrowseBody(browseId = DEFAULT_BROWSE_ID))?.getOrNull()
        }
        failed = moodsPage == null
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier
            .background(colorPalette.background0)
            .fillMaxSize()
    ) {
        item(key = "header", contentType = 0, span = { GridItemSpan(columns) }) {
            if (moodsPage == null && !failed) HeaderPlaceholder(modifier = Modifier.shimmer())
            else Header(title = stringResource(Res.string.moods_and_genres))
        }

        data?.let { page ->
            if (page.isNotEmpty()) page.fastForEachIndexed { i, (title, moods) ->
                item(key = "header:$i,$title", contentType = 0, span = { GridItemSpan(columns) }) {
                    BasicText(
                        text = title,
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )
                }

                itemsIndexed(
                    items = moods,
                    key = { j, item -> "item:$i,$j,${item.key}" }
                ) { _, mood ->
                    MoodItem(
                        mood = mood,
                        onClick = { mood.endpoint.browseId?.let { _ -> onMoodClick(mood) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp)
                    )
                }
            }
        }

        if (failed) item(key = "error", contentType = 0, span = { GridItemSpan(columns) }) {
            LoadError(onRetry = { attempt++ })
        } else if (moodsPage == null) item(key = "loading", contentType = 0, span = { GridItemSpan(columns) }) {
            ShimmerHost(modifier = Modifier.fillMaxWidth()) {
                repeat(4) {
                    SongItemPlaceholder(thumbnailSize = Dimensions.thumbnails.song)
                }
            }
        }
    }
}
