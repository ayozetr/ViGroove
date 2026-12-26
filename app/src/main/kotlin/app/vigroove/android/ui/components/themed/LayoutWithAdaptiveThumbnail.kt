package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.thumbnail
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.shimmer
import app.vigroove.core.ui.utils.coverSize
import app.vigroove.core.ui.utils.isLandscape
import app.vigroove.core.ui.utils.px
import app.vigroove.core.ui.utils.windowSize
import coil3.compose.AsyncImage
import com.valentinilk.shimmer.shimmer

@Composable
fun LayoutWithAdaptiveThumbnail(
    thumbnailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val content = remember { movableContentOf(content) }
    // La portada llega después de componer: quedándose con la primera, en horizontal salía vacía para siempre.
    val currentThumbnailContent by rememberUpdatedState(thumbnailContent)
    val movableThumbnail = remember { movableContentOf { currentThumbnailContent() } }

    if (isLandscape) Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        movableThumbnail()
        content()
    } else Box(modifier = modifier) { content() }
}

fun adaptiveThumbnailContent(
    isLoading: Boolean,
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape? = null
): @Composable () -> Unit = {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(horizontal = 8.dp, vertical = 16.dp)
    ) {
        val (colorPalette, _, _, thumbnailShape) = LocalAppearance.current
        val thumbnailSize = coverSize(maxWidth = maxWidth, maxHeight = maxHeight, window = windowSize)

        val innerModifier = Modifier
            .clip(shape ?: thumbnailShape)
            .size(thumbnailSize)

        if (isLoading) Spacer(
            modifier = innerModifier
                .shimmer()
                .background(colorPalette.shimmer)
        ) else AsyncImage(
            model = url?.thumbnail(thumbnailSize.px),
            contentDescription = null,
            modifier = innerModifier.background(colorPalette.background1)
        )
    }
}
