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
     * Índice `videoId → ruta`, construido con **UNA** lectura del directorio.
     *
     * Antes no existía y [localPath] listaba el directorio ENTERO en cada llamada. Eso sería tolerable si se
     * llamara de vez en cuando, pero se llama desde composables: `DownloadButton` es **una fila por canción**
     * y `PlaylistDownloadIcon` hace `items.all { isDownloaded(...) }` — o sea **una lectura de directorio por
     * tema**, repetida en cada recomposición. Con una playlist de 67 temas eran 67 listados de golpe.
     *
     * `@Volatile` + `synchronized` porque lo tocan el hilo de UI (lectura) y las corrutinas de descarga.
     */
    @Volatile private var index: Map<String, String>? = null

    private fun ensureIndex(): Map<String, String> = index ?: synchronized(this) {
        index ?: buildIndex().also { index = it }
    }

    private fun buildIndex(): Map<String, String> =
        downloadsDir.listFiles { f -> f.isFile && f.extension.lowercase() !in partialExts }
            ?.associate { it.name.substringBeforeLast('.') to it.absolutePath }
            .orEmpty()

    /** Rehace el índice. Solo hace falta si el directorio cambia por fuera de la app. */
    fun refresh() = synchronized(this) { index = buildIndex() }

    /**
     * Ruta del fichero descargado para un videoId, o null.
     *
     * Se EXCLUYEN los ficheros a medias: yt-dlp descarga a `<id>.m4a.part` y renombra al terminar, así que
     * un `startsWith("$videoId.")` a secas los daba por buenos. Consecuencia: una descarga interrumpida
     * dejaba un `.part` que la app tomaba por descargado **para siempre** — no dejaba re-descargar (ver
     * [download]) y cada reproducción abría un fichero truncado, sin forma de arreglarlo desde la UI.
     *
     * Se comprueba que el fichero siga estando: es **un `stat`**, no un listado, y así el índice se cura solo
     * si borras descargas por fuera de la app — que es lo único que puede desactualizarlo.
     */
    fun localPath(videoId: String): String? {
        val path = ensureIndex()[videoId] ?: return null
        if (File(path).isFile) return path
        synchronized(this) { index = index?.minus(videoId) }
        return null
    }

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
                // El fichero acaba de aparecer: hay que meterlo en el índice ANTES de preguntar por él, o
                // `isDownloaded` miraría el índice viejo y daría por fallida una descarga que fue bien.
                if (ok) indexDownloaded(item.id)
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
        // Se drena la salida en un future (no bloquea aquí) y `waitFor` lleva un límite. Sin esto, una
        // descarga colgada —yt-dlp que no cierra la salida— retenía su permiso del limitador para siempre y,
        // con tres así, bloqueaba TODAS las descargas siguientes hasta reiniciar. El límite es muy holgado
        // (10 min) para no cortar una descarga lenta legítima; drenar en paralelo evita que yt-dlp se atasque
        // si llena el buffer de salida.
        val drain = java.util.concurrent.CompletableFuture.runAsync {
            runCatching { process.inputStream.bufferedReader().forEachLine { /* progreso; ignorado */ } }
        }
        val finished = process.waitFor(10, java.util.concurrent.TimeUnit.MINUTES)
        if (!finished) {
            process.destroyForcibly()
            drain.cancel(true)
            cleanupAttempt(videoId)
            return false
        }
        val ok = process.exitValue() == 0
        if (!ok) cleanupAttempt(videoId) // que un intento fallido no deje basura que bloquee reintentar
        return ok
    }

    /**
     * Mete en el índice el fichero recién descargado de [videoId], sin rehacerlo entero.
     *
     * Busca solo lo suyo (`<videoId>.*`), que es un filtro sobre el listado pero **una vez por descarga**, no
     * una por fila de la lista. Si el índice aún no se ha construido, no se toca: se construirá al primer uso
     * y ya verá este fichero.
     */
    private fun indexDownloaded(videoId: String) {
        val file = downloadsDir.listFiles { f ->
            f.isFile && f.name.startsWith("$videoId.") && f.extension.lowercase() !in partialExts
        }?.firstOrNull() ?: return
        synchronized(this) { index = index?.plus(videoId to file.absolutePath) }
    }

    /**
     * Borra TODO lo de [videoId] tras un intento fallido/cortado. Ojo: NO se filtra por `partialExts`, porque
     * con `--no-part` yt-dlp escribe directo al fichero FINAL (`<id>.m4a`), así que un corte deja un `<id>.m4a`
     * truncado —no un `.part`— que si no se borra, buildIndex lo toma por descarga buena (isDownloaded=true
     * para siempre, audio corrupto y sin poder reintentar). Un intento fallido no debe dejar ningún fichero.
     */
    private fun cleanupAttempt(videoId: String) {
        downloadsDir.listFiles { f -> f.isFile && f.name.startsWith("$videoId.") }
            ?.forEach { runCatching { it.delete() } }
    }

    private fun setPhase(id: String, phase: DownloadPhase) = _states.update { it + (id to phase) }
}
