package app.vigroove.android.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.vigroove.player.YtDlpUpdater
import kotlinx.coroutines.launch

/**
 * Ajustes → About → yt-dlp: ver la versión y actualizarla.
 *
 * **Esto no es una comodidad, es lo que evita que cada release caduque.** YouTube rompe la extracción cada
 * pocas semanas; sin una vía de actualización, el AppImage publicado hoy deja de reproducir en un mes y la
 * única salida sería republicarlo entero.
 *
 * Es MANUAL a propósito, no automático al arrancar: bajarse y ejecutar código nuevo sin que el usuario lo
 * pida es justo lo que no debe hacer una app que se distribuye como AppImage. Aquí lo decide él, y puede
 * volver atrás.
 */
@Composable
fun YtDlpGroup() {
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // La versión se pregunta al propio yt-dlp (`--version`), no se guarda por nuestra cuenta: así también
    // sale bien si el usuario lo cambió por fuera, y no hay dos fuentes de verdad que se contradigan.
    suspend fun refresh() { installed = YtDlpUpdater.installedVersion() }
    LaunchedEffect(Unit) { refresh() }

    val updated = remember { YtDlpUpdater.zipapp }

    SettingsGroup(
        title = "yt-dlp",
        description = "ViGroove uses yt-dlp to play from YouTube. YouTube breaks it every few weeks, so " +
            "updating it here fixes playback without waiting for a new ViGroove release."
    ) {
        SettingsEntry(
            title = if (busy) "Checking…" else "Update yt-dlp",
            text = status
                ?: installed?.let { "Version $it" }
                ?: "Couldn't run yt-dlp.",
            isEnabled = !busy,
            onClick = {
                if (busy) return@SettingsEntry
                busy = true
                status = null
                scope.launch {
                    status = when (val result = YtDlpUpdater.update()) {
                        is YtDlpUpdater.Result.Updated -> "Updated to ${result.version}."
                        is YtDlpUpdater.Result.AlreadyCurrent -> "Version ${result.version} — already the latest."
                        is YtDlpUpdater.Result.Failed -> result.reason
                    }
                    refresh()
                    busy = false
                }
            }
        )

        // Solo aparece si hay algo a lo que volver. Si una versión nueva de yt-dlp sale rota (pasa), esto
        // devuelve a la del AppImage sin tener que ir a borrar ficheros a mano.
        if (updated.exists()) {
            SettingsEntry(
                title = "Revert to the bundled version",
                text = "Undo the update and go back to the yt-dlp that ViGroove shipped with.",
                isEnabled = !busy,
                onClick = {
                    YtDlpUpdater.revertToBundled()
                    status = null
                    scope.launch { refresh() }
                }
            )
        }
    }
}
