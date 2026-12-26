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
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DownloadPhase { Idle, Downloading, Downloaded, Failed }

/**
 * Descargas offline con el binario yt-dlp (empaquetado en el AppImage). El fichero se guarda como
 * `~/.local/share/ViGroove/downloads/<videoId>.<ext>` y el estado "descargado" se deriva del propio
 * fichero (no requiere persistencia extra). `-f bestaudio` sin `--extract-audio` → no requiere ffmpeg.
 */
object DownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val limiter = Semaphore(3)

    /**
     * Donde escribe yt-dlp hasta que termina. Es una SUBCARPETA de las descargas a propósito: el índice solo
     * mira ficheros sueltos, así que lo de aquí nunca cuenta como descargado, y al estar en el mismo disco
     * pasarlo a su sitio es un renombrado atómico.
     *
     * Lo que haya al arrancar es de una sesión que se cerró a media descarga: sobra.
     */
    private val stagingDir: File by lazy {
        File(downloadsDir, ".tmp").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    /** yt-dlp en marcha, para no dejarlos huérfanos al cerrar. */
    private val running = ConcurrentHashMap.newKeySet<Process>()

    @Volatile private var closing = false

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
        val out = File(stagingDir, "$videoId.%(ext)s").absolutePath
        val process = ProcessBuilder(
            YtDlp.path, "-f", "bestaudio", "--no-warnings", "--no-playlist", "--no-part",
            "-o", out, "https://www.youtube.com/watch?v=$videoId"
        ).redirectErrorStream(true).start()
        running += process
        // Cerrar justo entre el arranque y el registro lo dejaría vivo: se vuelve a mirar ya apuntado.
        if (closing) process.killTree()
        try {
            // Se drena la salida en un future (no bloquea aquí) y `waitFor` lleva un límite. Sin esto, una
            // descarga colgada —yt-dlp que no cierra la salida— retenía su permiso del limitador para siempre y,
            // con tres así, bloqueaba TODAS las descargas siguientes hasta reiniciar. El límite es muy holgado
            // (10 min) para no cortar una descarga lenta legítima; drenar en paralelo evita que yt-dlp se atasque
            // si llena el buffer de salida.
            CompletableFuture.runAsync {
                runCatching { process.inputStream.bufferedReader().forEachLine { /* progreso; ignorado */ } }
            }
            val finished = process.waitFor(10, TimeUnit.MINUTES)
            if (!finished) process.killTree()
            return finished && process.exitValue() == 0 && publishDownload(stagingDir, downloadsDir, videoId)
        } finally {
            running -= process
            // Que un intento fallido no deje restos: el siguiente empieza de cero.
            stagingDir.listFiles { f -> f.name.startsWith("$videoId.") }?.forEach { runCatching { it.delete() } }
        }
    }

    /** Mata las descargas en curso. Lo llama el cierre de la app. */
    fun shutdown() {
        closing = true
        running.forEach { it.killTree() }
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

    private fun setPhase(id: String, phase: DownloadPhase) = _states.update { it + (id to phase) }
}

/**
 * Pasa la descarga ya terminada de [staging] a [target]. Es lo ÚLTIMO que se hace: un fichero solo aparece en
 * la carpeta de descargas si está entero. Devuelve `false` si no había nada que mover.
 */
internal fun publishDownload(staging: File, target: File, videoId: String): Boolean {
    val done = staging.listFiles { f -> f.isFile && f.length() > 0 && f.name.startsWith("$videoId.") }
        ?.firstOrNull() ?: return false
    Files.move(done.toPath(), File(target, done.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
    return true
}
