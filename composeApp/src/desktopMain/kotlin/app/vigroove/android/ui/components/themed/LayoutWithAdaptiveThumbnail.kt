package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.isLandscape
import coil3.compose.AsyncImage
import androidx.compose.ui.unit.Dp
import app.vigroove.android.ui.items.PlaylistCover
import app.vigroove.core.ui.utils.px

/**
 * Layout adaptativo de ViTune para pantallas de detalle (álbum/artista/playlist):
 * en **horizontal** (ventana ancha de escritorio) la carátula va a la IZQUIERDA acotada por la
 * altura, y el contenido (lista) a la derecha; en **vertical** solo el contenido (la carátula se
 * pinta como cabecera dentro de la lista). Réplica de `LayoutWithAdaptiveThumbnail` del original.
 */
@Composable
fun LayoutWithAdaptiveThumbnail(
    thumbnailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (isLandscape) Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        thumbnailContent()
        Box(modifier = Modifier.weight(1f)) { content() }
    } else Box(modifier = modifier) { content() }
}

/**
 * Igual que [adaptiveThumbnailContent] pero para una **playlist**: pinta su portada propia o el mosaico
 * 2×2 de sus temas, es decir **lo mismo que enseña la rejilla de Playlists** (ver `PlaylistCover`).
 */
@Composable
fun adaptivePlaylistCover(thumbnails: List<String>): @Composable () -> Unit = {
    AdaptiveThumbnailBox { size, boxModifier ->
        PlaylistCover(thumbnails = thumbnails, sizePx = size.px, modifier = boxModifier)
    }
}

/**
 * Carátula adaptativa: en horizontal se dimensiona por la ALTURA disponible (no por el ancho, que en
 * escritorio es enorme); en vertical ocupa el ancho de la lista. Se usa tanto como panel izquierdo
 * (horizontal) como cabecera de la lista (vertical).
 */
fun adaptiveThumbnailContent(
    url: String?,
    shape: Shape? = null
): @Composable () -> Unit = {
    AdaptiveThumbnailBox(shape = shape) { _, boxModifier ->
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = boxModifier
        )
    }
}

/**
 * El "hueco" de la carátula adaptativa: calcula su lado y le pasa a [content] ese tamaño y el modifier ya
 * recortado/dimensionado. Lo comparten la carátula de un solo tema y la de una playlist (que puede ser un
 * mosaico), para que las dos midan y se recorten igual.
 */
@Composable
fun AdaptiveThumbnailBox(
    shape: Shape? = null,
    content: @Composable (size: Dp, modifier: Modifier) -> Unit
) {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
    ) {
        val (colorPalette, _, _, thumbnailShape) = LocalAppearance.current
        val thumbnailSize =
            if (isLandscape) (maxHeight - 96.dp - Dimensions.items.collapsedPlayerHeight).coerceAtLeast(0.dp)
            else maxWidth
        content(
            thumbnailSize,
            Modifier
                .clip(shape ?: thumbnailShape)
                .size(thumbnailSize)
                .background(colorPalette.background1)
        )
    }
}
