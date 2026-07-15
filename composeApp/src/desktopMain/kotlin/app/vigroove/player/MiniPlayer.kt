package app.vigroove.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.vigroove.core.ui.utils.roundedShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.collapsedPlayerProgressBar
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.pause
import app.vigroove.composeapp.generated.resources.play
import app.vigroove.composeapp.generated.resources.play_skip_back
import app.vigroove.composeapp.generated.resources.play_skip_forward

/**
 * Barra de mini-player (estado colapsado), con el look de ViTune: el progreso pintado como
 * fondo tras la fila, miniatura, título/artista y controles anterior / play-pausa / siguiente.
 * Sólo visible cuando hay un item en reproducción.
 */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onExpand: () -> Unit = {}) {
    val controller = LocalPlayerController.current ?: return
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current

    val item by controller.currentItem.collectAsState()
    val current = item ?: return

    // Carátula en alta resolución (Deezer, cacheada) para que coincida con la del player grande.
    var cover by remember(current.id) { mutableStateOf(current.artworkUrl) }
    LaunchedEffect(current.id) {
        CoverArt.forItem(current.id, current.artist, current.title, current.artworkUrl)?.let { cover = it }
    }

    val isPlaying by controller.isPlaying.collectAsState()
    val position by controller.positionMs.collectAsState()
    val duration by controller.durationMs.collectAsState()

    Box(modifier = modifier.fillMaxWidth().height(64.dp).background(colorPalette.background1)) {
        // Progreso como barra de fondo (fiel al collapsedPlayerProgressBar del original), con avance suave.
        MiniProgressBar(position, duration, isPlaying, colorPalette.collapsedPlayerProgressBar)

        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight().clickable { onExpand() }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(8.dp).size(48.dp).clip(thumbnailShape).background(colorPalette.background0)
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                BasicText(
                    text = current.title.orEmpty(),
                    style = typography.xs.semiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    text = current.artist.orEmpty(),
                    style = typography.xs.semiBold.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (app.vigroove.desktop.data.PlayerPreferences.showPreviousButtonInMiniPlayer) {
                MiniButton(Res.drawable.play_skip_back, controller::previous)
            }
            MiniButton(if (isPlaying) Res.drawable.pause else Res.drawable.play, controller::playPause)
            MiniButton(Res.drawable.play_skip_forward, controller::next)
        }
    }
}

/** Barra de progreso de fondo del mini-player, con avance suave por frames (aislada para no recomponer todo). */
@Composable
private fun MiniProgressBar(position: Long, duration: Long, isPlaying: Boolean, color: Color) {
    val smooth = rememberSmoothPosition(position, duration, isPlaying)
    val progress = if (duration > 0) (smooth.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progress).background(color))
}

@Composable
private fun MiniButton(icon: DrawableResource, onClick: () -> Unit) {
    val colorPalette = LocalAppearance.current.colorPalette
    Box(
        // `clip` ANTES de `clickable`: si no, el resalte de pulsación se pinta como un cuadrado a escuadra.
        modifier = Modifier.size(48.dp).clip(12.dp.roundedShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier.size(22.dp)
        )
    }
}
