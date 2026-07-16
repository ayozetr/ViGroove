package app.vigroove.android.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.checking
import app.vigroove.composeapp.generated.resources.format_ytdlp_current
import app.vigroove.composeapp.generated.resources.format_ytdlp_updated
import app.vigroove.composeapp.generated.resources.format_ytdlp_version
import app.vigroove.composeapp.generated.resources.revert_ytdlp
import app.vigroove.composeapp.generated.resources.revert_ytdlp_description
import app.vigroove.composeapp.generated.resources.update_ytdlp
import app.vigroove.composeapp.generated.resources.ytdlp_description
import app.vigroove.composeapp.generated.resources.ytdlp_not_available
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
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

    // Los mensajes de resultado se resuelven AQUÍ y no dentro de `YtDlpUpdater`: los `stringResource` solo
    // valen en un @Composable, y meter recursos en la capa de red la ataría a la UI. El actualizador
    // devuelve un `Result` tipado y esta pantalla decide cómo se lee en cada idioma.
    val updating = stringResource(Res.string.checking)
    val updateTitle = stringResource(Res.string.update_ytdlp)
    val cantRun = stringResource(Res.string.ytdlp_not_available)

    SettingsGroup(
        title = "yt-dlp",   // nombre propio: no se traduce
        description = stringResource(Res.string.ytdlp_description)
    ) {
        SettingsEntry(
            title = if (busy) updating else updateTitle,
            text = status
                ?: installed?.let { stringResource(Res.string.format_ytdlp_version, it) }
                ?: cantRun,
            isEnabled = !busy,
            onClick = {
                if (busy) return@SettingsEntry
                busy = true
                status = null
                scope.launch {
                    status = when (val result = YtDlpUpdater.update()) {
                        is YtDlpUpdater.Result.Updated ->
                            getString(Res.string.format_ytdlp_updated, result.version)
                        is YtDlpUpdater.Result.AlreadyCurrent ->
                            getString(Res.string.format_ytdlp_current, result.version)
                        // `reason` viene del actualizador y NO está traducido: son fallos de red/checksum
                        // que hay que poder buscar tal cual y pegar en un issue.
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
                title = stringResource(Res.string.revert_ytdlp),
                text = stringResource(Res.string.revert_ytdlp_description),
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
