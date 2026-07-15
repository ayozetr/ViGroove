package app.vigroove.android.ui.components.themed

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.download
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.player.DownloadManager
import app.vigroove.player.DownloadPhase
import app.vigroove.player.PlayableItem

/** Botón de descarga por canción (icono `download`; spinner mientras descarga; accent si descargado). */
@Composable
fun DownloadButton(item: PlayableItem, modifier: Modifier = Modifier) {
    val colorPalette = LocalAppearance.current.colorPalette
    val states by DownloadManager.states.collectAsState()
    val phase = states[item.id] ?: if (DownloadManager.isDownloaded(item.id)) DownloadPhase.Downloaded else DownloadPhase.Idle

    AnimatedContent(targetState = phase, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "download") { p ->
        when (p) {
            DownloadPhase.Downloading ->
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colorPalette.accent)
            DownloadPhase.Downloaded ->
                HeaderIconButton(icon = Res.drawable.download, color = colorPalette.accent, onClick = {}, modifier = modifier, enabled = false)
            else ->
                HeaderIconButton(icon = Res.drawable.download, color = colorPalette.text, onClick = { DownloadManager.download(item) }, modifier = modifier)
        }
    }
}

/** Botón de descarga de toda una lista (cabecera de álbum/playlist); oculto si ya está todo descargado. */
@Composable
fun PlaylistDownloadIcon(items: List<PlayableItem>, modifier: Modifier = Modifier) {
    val colorPalette = LocalAppearance.current.colorPalette
    val states by DownloadManager.states.collectAsState()
    val anyDownloading = items.any { states[it.id] == DownloadPhase.Downloading }
    val allDone = items.isNotEmpty() && items.all { DownloadManager.isDownloaded(it.id) }

    when {
        anyDownloading ->
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colorPalette.accent)
        !allDone ->
            HeaderIconButton(
                icon = Res.drawable.download,
                color = colorPalette.text,
                onClick = { items.forEach { DownloadManager.download(it) } },
                modifier = modifier
            )
    }
}
