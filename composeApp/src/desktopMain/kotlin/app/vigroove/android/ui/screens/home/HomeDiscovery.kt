package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import app.vigroove.android.LocalPlayerAwareWindowInsets
import app.vigroove.android.ui.components.FadingRow
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.components.themed.TextPlaceholder
import app.vigroove.android.ui.items.AlbumItem
import app.vigroove.android.ui.items.AlbumItemPlaceholder
import app.vigroove.android.ui.items.SongItem
import app.vigroove.android.utils.center
import app.vigroove.android.utils.color
import app.vigroove.android.utils.rememberSnapLayoutInfo
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.shimmer
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.playingSong
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.requests.discoverPage
import org.jetbrains.compose.resources.stringResource
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.discover
import app.vigroove.composeapp.generated.resources.moods_and_genres
import app.vigroove.composeapp.generated.resources.new_released_albums
import app.vigroove.composeapp.generated.resources.trending
import app.vigroove.composeapp.generated.resources.more
import app.vigroove.composeapp.generated.resources.error_message
import app.vigroove.composeapp.generated.resources.search

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeDiscovery(
    onMoodClick: (mood: Innertube.Mood.Item) -> Unit,
    onNewReleaseAlbumClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onMoreMoodsClick: () -> Unit,
    onMoreAlbumsClick: () -> Unit,
    onPlaylistClick: (browseId: String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val windowInsets = LocalPlayerAwareWindowInsets.current
    val playerController = LocalPlayerController.current
    val (currentId, playing) = playingSong()

    val scrollState = rememberScrollState()
    val moodGridState = rememberLazyGridState()

    val endPaddingValues = windowInsets
        .only(WindowInsetsSides.End)
        .asPaddingValues()

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)
        .padding(endPaddingValues)

    var discoverPage by remember { mutableStateOf<Result<Innertube.DiscoverPage>?>(null) }

    LaunchedEffect(Unit) {
        if (discoverPage?.isSuccess != true) discoverPage = Innertube.discoverPage()
    }

    BoxWithConstraints {
        val widthFactor = if (isLandscape && maxWidth * 0.475f >= 320.dp) 0.475f else 0.75f
        val moodSnapLayoutInfoProvider = rememberSnapLayoutInfo(
            lazyGridState = moodGridState,
            positionInLayout = { layoutSize, itemSize ->
                layoutSize * widthFactor / 2f - itemSize / 2f
            }
        )
        val itemWidth = maxWidth * widthFactor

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
                title = stringResource(Res.string.discover),
                modifier = Modifier.padding(endPaddingValues)
            )

            discoverPage?.getOrNull()?.let { page ->
                if (page.moods.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FadingRow(
                            modifier = Modifier.weight(
                                weight = 1f,
                                fill = false
                            )
                        ) {
                            BasicText(
                                text = stringResource(Res.string.moods_and_genres),
                                style = typography.m.semiBold,
                                modifier = sectionTextModifier
                            )
                        }

                        SecondaryTextButton(
                            text = stringResource(Res.string.more),
                            onClick = onMoreMoodsClick,
                            modifier = sectionTextModifier
                        )
                    }

                    LazyHorizontalGrid(
                        state = moodGridState,
                        rows = GridCells.Fixed(4),
                        flingBehavior = rememberSnapFlingBehavior(moodSnapLayoutInfoProvider),
                        contentPadding = endPaddingValues,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((4 * (64 + 4)).dp)
                    ) {
                        items(
                            items = page.moods.sortedBy { it.title },
                            key = { it.endpoint.params ?: it.title }
                        ) {
                            MoodItem(
                                mood = it,
                                onClick = { it.endpoint.browseId?.let { _ -> onMoodClick(it) } },
                                modifier = Modifier
                                    .width(itemWidth)
                                    .padding(4.dp)
                            )
                        }
                    }
                }

                if (page.newReleaseAlbums.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FadingRow(
                            modifier = Modifier.weight(
                                weight = 1f,
                                fill = false
                            )
                        ) {
                            BasicText(
                                text = stringResource(Res.string.new_released_albums),
                                style = typography.m.semiBold,
                                modifier = sectionTextModifier
                            )
                        }

                        SecondaryTextButton(
                            text = stringResource(Res.string.more),
                            onClick = onMoreAlbumsClick,
                            modifier = sectionTextModifier
                        )
                    }

                    LazyRow(contentPadding = endPaddingValues) {
                        items(items = page.newReleaseAlbums, key = { it.key }) {
                            AlbumItem(
                                album = it,
                                thumbnailSize = Dimensions.thumbnails.album,
                                alternative = true,
                                modifier = Modifier.clickable(onClick = { onNewReleaseAlbumClick(it.key) })
                            )
                        }
                    }
                }

                if (page.trending.songs.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FadingRow(
                            modifier = Modifier.weight(
                                weight = 1f,
                                fill = false
                            )
                        ) {
                            BasicText(
                                text = stringResource(Res.string.trending),
                                style = typography.m.semiBold,
                                modifier = sectionTextModifier
                            )
                        }

                        page.trending.endpoint?.browseId?.let { browseId ->
                            SecondaryTextButton(
                                text = stringResource(Res.string.more),
                                onClick = { onPlaylistClick(browseId) },
                                modifier = sectionTextModifier
                            )
                        }
                    }

                    val trendingGridState = rememberLazyGridState()
                    val trendingSnapLayoutInfoProvider = rememberSnapLayoutInfo(
                        lazyGridState = trendingGridState,
                        positionInLayout = { layoutSize, itemSize ->
                            (layoutSize * widthFactor / 2f - itemSize / 2f)
                        }
                    )

                    LazyHorizontalGrid(
                        state = trendingGridState,
                        rows = GridCells.Fixed(4),
                        flingBehavior = rememberSnapFlingBehavior(trendingSnapLayoutInfoProvider),
                        contentPadding = endPaddingValues,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((Dimensions.thumbnails.song + Dimensions.items.verticalPadding * 2) * 4)
                    ) {
                        items(
                            items = page.trending.songs,
                            key = Innertube.SongItem::key
                        ) { song ->
                            SongItem(
                                song = song,
                                thumbnailSize = Dimensions.thumbnails.song,
                                modifier = Modifier
                                    .clickable {
                                        val playable = page.trending.songs.mapNotNull { it.toPlayableItem() }
                                        val idx = playable.indexOfFirst {
                                            it.id == song.info?.endpoint?.videoId
                                        }
                                        if (idx >= 0) playerController?.forcePlayAtIndex(playable, idx)
                                    }
                                    .animateItem(fadeInSpec = null, fadeOutSpec = null)
                                    .width(itemWidth),
                                showDuration = false,
                                isPlaying = playing && currentId == song.key
                            )
                        }
                    }
                }
            } ?: discoverPage?.exceptionOrNull()?.let {
                BasicText(
                    text = stringResource(Res.string.error_message),
                    style = typography.s.secondary.center,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(all = 16.dp)
                )
            } ?: ShimmerHost {
                TextPlaceholder(modifier = sectionTextModifier)
                LazyHorizontalGrid(
                    state = moodGridState,
                    rows = GridCells.Fixed(4),
                    flingBehavior = rememberSnapFlingBehavior(moodSnapLayoutInfoProvider),
                    contentPadding = endPaddingValues,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4 * (Dimensions.items.moodHeight + 4.dp))
                ) {
                    items(16) {
                        MoodItemPlaceholder(
                            width = itemWidth,
                            modifier = Modifier.padding(4.dp)
                        )
                    }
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
            }
        }

        FloatingActionsContainerWithScrollToTop(
            scrollState = scrollState,
            icon = Res.drawable.search,
            onClick = onSearchClick
        )
    }
}

@Composable
fun MoodItem(
    mood: Innertube.Mood.Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalAppearance.current.typography
    val thumbnailShape = LocalAppearance.current.thumbnailShape

    val color by remember { derivedStateOf { Color(mood.stripeColor) } }

    ElevatedCard(
        modifier = modifier.height(Dimensions.items.moodHeight),
        shape = thumbnailShape,
        colors = CardDefaults.elevatedCardColors(containerColor = color)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { onClick() },
            contentAlignment = Alignment.CenterStart
        ) {
            BasicText(
                text = mood.title,
                style = typography.xs.semiBold.color(
                    if (color.luminance() >= 0.5f) Color.Black else Color.White
                ),
                modifier = Modifier.padding(start = 24.dp)
            )
        }
    }
}

@Composable
fun MoodItemPlaceholder(
    width: Dp,
    modifier: Modifier = Modifier
) = Spacer(
    modifier = modifier
        .background(
            color = LocalAppearance.current.colorPalette.shimmer,
            shape = LocalAppearance.current.thumbnailShape
        )
        .size(
            width = width,
            height = Dimensions.items.moodHeight
        )
)
