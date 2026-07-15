package app.vigroove.android.ui.screens.searchresult

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.ShimmerHost
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.utils.plus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lista paginada genérica (port de ViTune): carga por continuación al llegar al final + shimmer. */
@Composable
inline fun <T : Innertube.Item> ItemsPage(
    tag: String,
    crossinline header: @Composable () -> Unit,
    crossinline itemContent: @Composable LazyItemScope.(T) -> Unit,
    noinline itemPlaceholderContent: @Composable () -> Unit,
    emptyItemsText: String,
    noinline provider: suspend (String?) -> Result<Innertube.ItemsPage<T>?>?,
    modifier: Modifier = Modifier,
    initialPlaceholderCount: Int = 8,
    continuationPlaceholderCount: Int = 3,
    // Transforma la lista antes de mostrarla (p. ej. ordenar por año). Se aplica a lo acumulado en cada página.
    noinline transform: ((List<T>) -> List<T>)? = null
) {
    val (_, typography) = LocalAppearance.current
    val updatedProvider by rememberUpdatedState(provider)
    val lazyListState = rememberLazyListState()
    var itemsPage by remember(tag) { mutableStateOf<Innertube.ItemsPage<T>?>(null) }

    val shouldLoad by remember {
        derivedStateOf { lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" } }
    }

    LaunchedEffect(shouldLoad, updatedProvider) {
        if (!shouldLoad) return@LaunchedEffect
        withContext(Dispatchers.IO) { updatedProvider(itemsPage?.continuation) }
            ?.onSuccess { page ->
                if (page == null) {
                    if (itemsPage == null) itemsPage = Innertube.ItemsPage(null, null)
                } else itemsPage = itemsPage + page
            }
            ?.onFailure { itemsPage = itemsPage?.copy(continuation = null) }
    }

    Box(modifier = modifier) {
        LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
            item(key = "header", contentType = "header") { header() }

            val displayed = itemsPage?.items?.let { if (transform != null) transform(it) else it } ?: emptyList()
            items(items = displayed, key = Innertube.Item::key, itemContent = itemContent)

            if (itemsPage != null && itemsPage?.items.isNullOrEmpty()) item(key = "empty") {
                BasicText(
                    text = emptyItemsText,
                    style = typography.xs.secondary.center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 32.dp).fillMaxWidth()
                )
            }

            if (!(itemsPage != null && itemsPage?.continuation == null)) item(key = "loading") {
                val isFirstLoad = itemsPage?.items.isNullOrEmpty()
                ShimmerHost(modifier = if (isFirstLoad) Modifier.fillParentMaxSize() else Modifier) {
                    repeat(if (isFirstLoad) initialPlaceholderCount else continuationPlaceholderCount) {
                        itemPlaceholderContent()
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}
