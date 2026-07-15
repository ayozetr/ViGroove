package app.vigroove.android.ui.items

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import app.vigroove.android.utils.thumbnail
import app.vigroove.desktop.data.Database
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Portadas que representan a una playlist, en orden de preferencia: **la suya propia** (la que trae un
 * import de Spotify/Deezer/…) o, si no tiene, **las de sus primeros temas** (hasta 4, para el mosaico).
 *
 * OJO: la propia se lee de `PlaylistPreview.thumbnail`, NO de `preview.playlist.thumbnail` — esa propiedad
 * reconstruye un `Playlist` a partir de id+name y descarta el thumbnail, así que siempre daría null.
 */
@Composable
fun rememberPlaylistThumbnails(playlistId: Long, ownThumbnail: String?): List<String> {
    val thumbnails by remember(playlistId, ownThumbnail) {
        ownThumbnail
            ?.takeIf { it.isNotBlank() }
            ?.let { flowOf(listOf(it)) }
            ?: Database
                .playlistThumbnailUrls(playlistId)
                .distinctUntilChanged()
                // `filterNotNull` NO es decorativo: `Song.thumbnailUrl` es nullable y la query lo declara
                // `List<String>`, así que un tema sin portada (típico en local) mete un null que revienta.
                .map { urls -> urls.filterNotNull() }
    }.collectAsState(initial = emptyList(), context = Dispatchers.IO)

    return thumbnails
}

/**
 * Pinta [thumbnails] como UNA portada (si solo hay una distinta) o como **mosaico 2×2**.
 *
 * Vive aquí, y no dentro de `PlaylistItem`, porque lo usan **la rejilla de Playlists y la cabecera de la
 * propia playlist**: así las dos enseñan exactamente lo mismo. Antes la cabecera sacaba la portada del
 * primer tema y la rejilla un mosaico, y no cuadraban.
 *
 * [sizePx] es el lado en píxeles al que se pedirán las imágenes (cada cuadrante pide la mitad).
 */
@Composable
fun PlaylistCover(
    thumbnails: List<String>,
    sizePx: Int,
    modifier: Modifier = Modifier
) {
    if (thumbnails.toSet().size == 1) AsyncImage(
        model = thumbnails.first().thumbnail(sizePx),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
    ) else Box(modifier = modifier) {
        listOf(
            Alignment.TopStart,
            Alignment.TopEnd,
            Alignment.BottomStart,
            Alignment.BottomEnd
        ).forEachIndexed { index, alignment ->
            AsyncImage(
                model = thumbnails.getOrNull(index).thumbnail(sizePx / 2),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(alignment)
                    .fillMaxSize(.5f)
            )
        }
    }
}
