package app.vigroove.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.onClick
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.items.SongItemPlaceholder
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.compose.reordering.animateItemPlacement
import app.vigroove.compose.reordering.draggedItem
import app.vigroove.compose.reordering.rememberReorderingState
import app.vigroove.compose.reordering.reorder
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.reorder
import app.vigroove.composeapp.generated.resources.shuffle
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import coil3.compose.AsyncImage
import com.valentinilk.shimmer.shimmer
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/**
 * Cola de reproducción: pista actual resaltada, clic para saltar, clic derecho para el menú del tema,
 * botón para quitar y **asa para arrastrar y reordenar** (módulo compose:reordering). El cambio de
 * orden se aplica vía `moveItem`. El FAB baraja la cola conservando el tema que suena.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerQueue(modifier: Modifier = Modifier) {
    val controller = LocalPlayerController.current ?: return
    val menuState = LocalMenuState.current
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val scope = rememberCoroutineScope()

    val queue by controller.queue.collectAsState()
    val currentIndex by controller.currentIndex.collectAsState()
    // Mientras la radio descarga los temas relacionados la cola crece sola. Sin esto no había ninguna
    // señal de que estuviese pasando algo y "Start radio" parecía no hacer nada.
    val isLoadingRadio by controller.isLoadingRadio.collectAsState()

    val lazyListState = rememberLazyListState()
    val reorderingState = rememberReorderingState(
        lazyListState = lazyListState,
        key = queue,
        onDragEnd = { from, to -> controller.moveItem(from, to) }
    )

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            itemsIndexed(queue) { index, item ->
                val active = index == currentIndex
                // Carátula hi-res de Deezer (como el mini-player); cae en la de YouTube si no hay match. Cacheada.
                var cover by remember(item.id) { mutableStateOf(item.artworkUrl) }
                LaunchedEffect(item.id) { CoverArt.forItem(item.id, item.artist, item.title, item.artworkUrl)?.let { cover = it } }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItemPlacement(reorderingState)
                        .draggedItem(reorderingState, index)
                        .background(if (active) colorPalette.background2 else colorPalette.background0)
                        .clickable { controller.seekToItem(index) }
                        .onClick(
                            matcher = PointerMatcher.mouse(PointerButton.Secondary),
                            onClick = { menuState.display { MediaItemMenu(item, menuState::hide) } }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(Dimensions.thumbnails.song).clip(thumbnailShape)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = item.title.orEmpty(),
                            style = (if (active) typography.xs.semiBold else typography.xs).copy(
                                color = if (active) colorPalette.accent else colorPalette.text
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        BasicText(
                            text = item.artist.orEmpty(),
                            style = typography.xxs.secondary.medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    // Quitar de la cola.
                    Box(
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                            .clickable { controller.removeAt(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.close),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    // Asa de arrastre para reordenar.
                    Box(
                        modifier = Modifier.size(32.dp).reorder(reorderingState = reorderingState, index = index),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.reorder),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Huecos "fantasma" mientras baja la radio: son los temas que están a punto de aparecer.
            if (isLoadingRadio) item(key = "loading") {
                Column(modifier = Modifier.shimmer()) {
                    repeat(3) { index ->
                        SongItemPlaceholder(
                            thumbnailSize = Dimensions.thumbnails.song,
                            modifier = Modifier.alpha(1f - index * 0.125f).fillMaxWidth()
                        )
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyListState = lazyListState,
            icon = Res.drawable.shuffle,
            // Estorbaría justo donde sueltas el tema que estás arrastrando.
            visible = !reorderingState.isDragging,
            onClick = {
                // Como el original: primero sube al principio y, al terminar, baraja — así ves el tema
                // que queda de primero. `runCatching` por el ClassCastException de `animateScroll*`
                // bajo densidad fraccionaria (ver FloatingActionsContainer).
                scope.launch {
                    runCatching { lazyListState.animateScrollToItem(0) }
                    controller.shuffleQueue()
                }
            }
        )
    }
}
