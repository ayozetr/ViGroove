package app.vigroove.player

import app.vigroove.core.database.models.Song
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.downloadsDir
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

enum class DownloadPhase { Idle, Downloading, Downloaded, Failed }

/**
 * Descargas offline con el binario yt-dlp (empaquetado en el AppImage). El fichero se guarda como
 * `~/.local/share/ViGroove/downloads/<videoId>.<ext>` y el estado "descargado" se deriva del propio
 * fichero (no requiere persistencia extra). `-f bestaudio` sin `--extract-audio` → no requiere ffmpeg.
 */
object DownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val limiter = Semaphore(3)

    private val _states = MutableStateFlow<Map<String, DownloadPhase>>(emptyMap())
    val states = _states.asStateFlow()

    /** Sufijos de ficheros a medias que deja yt-dlp: NO son descargas válidas. */
    private val partialExts = setOf("part", "ytdl", "temp")

    /**
     * Ruta del fichero descargado para un videoId, o null.
     *
     * Se EXCLUYEN los ficheros a medias: yt-dlp descarga a `<id>.m4a.part` y renombra al terminar, así que
     * un `startsWith("$videoId.")` a secas los daba por buenos. Consecuencia: una descarga interrumpida
     * dejaba un `.part` que la app tomaba por descargado **para siempre** — no dejaba re-descargar (ver
     * [download]) y cada reproducción abría un fichero truncado, sin forma de arreglarlo desde la UI.
     */
    fun localPath(videoId: String): String? =
        downloadsDir.listFiles { f ->
            f.isFile && f.name.startsWith("$videoId.") && f.extension.lowercase() !in partialExts
        }?.firstOrNull()?.absolutePath

    fun isDownloaded(videoId: String) = localPath(videoId) != null

    fun phaseOf(videoId: String): DownloadPhase =
        _states.value[videoId] ?: if (isDownloaded(videoId)) DownloadPhase.Downloaded else DownloadPhase.Idle

    fun download(item: PlayableItem) {
        if (item.id.startsWith("local:") || isDownloaded(item.id)) return
        if (_states.value[item.id] == DownloadPhase.Downloading) return
        setPhase(item.id, DownloadPhase.Downloading)
        scope.launch {
            limiter.withPermit {
                val ok = runCatching { runYtDlp(item.id) }.getOrDefault(false)
                if (ok && isDownloaded(item.id)) {
                    Database.insert(
                        Song(
                            id = item.id,
                            title = item.title ?: "",
                            artistsText = item.artist,
                            durationText = item.durationText,
                            thumbnailUrl = item.artworkUrl,
                            explicit = item.explicit
                        )
                    )
                    setPhase(item.id, DownloadPhase.Downloaded)
                } else {
                    setPhase(item.id, DownloadPhase.Failed)
                }
            }
        }
    }

    private fun runYtDlp(videoId: String): Boolean {
        val out = File(downloadsDir, "$videoId.%(ext)s").absolutePath
        val process = ProcessBuilder(
            // `--no-part`: escribe directo al fichero final en vez de a un `.part` intermedio, así una
            // descarga cortada no deja un resto que luego se confunda con una descarga buena.
            YtDlp.path, "-f", "bestaudio", "--no-warnings", "--no-playlist", "--no-part",
            "-o", out, "https://www.youtube.com/watch?v=$videoId"
        ).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().forEachLine { /* progreso; ignorado en v1 */ }
        val ok = process.waitFor() == 0
        if (!ok) cleanupPartials(videoId) // que un intento fallido no deje basura que bloquee reintentar
        return ok
    }

    /** Borra los restos a medias de [videoId] (por si vienen de una versión anterior o de un corte). */
    private fun cleanupPartials(videoId: String) {
        downloadsDir.listFiles { f ->
            f.isFile && f.name.startsWith("$videoId.") && f.extension.lowercase() in partialExts
        }?.forEach { runCatching { it.delete() } }
    }

    private fun setPhase(id: String, phase: DownloadPhase) = _states.update { it + (id to phase) }
}
