package app.vigroove.android.service

import app.vigroove.android.utils.CoverArt
import app.vigroove.providers.radiobrowser.RadioMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Qué suena ahora en la emisora en curso, y la carátula del tema.
 *
 * Sin esto una radio solo enseñaba su nombre —en la notificación, en el reproductor y en el coche—, aunque
 * la emisora estuviera anunciando el título por ICY todo el rato. El escritorio ya lo hacía; esta es la
 * misma idea en Android, apoyada en el mismo [RadioMetadata], que por eso vive en un módulo compartido.
 *
 * Se sondea cada [POLL_SECONDS] en vez de mantener una segunda conexión abierta: cada sondeo abre, lee
 * ~16 KB y cierra. Así no se duplica el ancho de banda —que en el coche va por datos móviles— ni se deja al
 * servidor con dos conexiones por oyente, algo que muchos limitan por IP.
 *
 * No guarda ninguna referencia al reproductor ni al servicio: recibe un scope de fuera y devuelve lo que
 * encuentra por [onUpdate]. Un objeto de larga vida con el `Player` dentro sería una fuga del servicio.
 */
class RadioNowPlaying(
    private val scope: CoroutineScope,
    private val isPlaying: () -> Boolean,
    private val onUpdate: suspend (title: String?, artwork: String?) -> Unit
) {
    private var job: Job? = null

    /** URL de la emisora que se está sondeando, para no reiniciar el sondeo en cada evento del reproductor. */
    private var tracking: String? = null

    /**
     * Empieza (o para) el sondeo.
     *
     * Con `null` —o con algo que no sea una radio— se limpia el estado: si no, al pasar de una emisora a
     * una canción se quedaría colgado el último título en la notificación.
     */
    fun track(streamUrl: String?) {
        if (streamUrl == tracking) return
        tracking = streamUrl
        job?.cancel()
        job = null
        if (streamUrl == null) return

        job = scope.launch {
            var last: String? = null
            var first = true
            while (isActive) {
                // En pausa no se sondea: sería una conexión al servidor cada 30 s para saber qué suena en
                // algo que no está sonando.
                if (!isPlaying()) {
                    // Espera corta: al ponerla todavía está cargando, y con la larga pasaba medio minuto sin
                    // título.
                    delay(IDLE_MILLIS)
                    continue
                }

                val now = runCatching { RadioMetadata.nowPlaying(streamUrl) }.getOrNull()
                // La primera vez siempre: una emisora restaurada trae puesto el título de la última sesión.
                if (first || now != last) {
                    first = false
                    last = now
                    onUpdate(now, now?.let { artworkFor(it) })
                }
                delay(POLL_SECONDS * 1000)
            }
        }
    }

    fun release() {
        job?.cancel()
        job = null
        tracking = null
    }

    /**
     * Carátula del tema a partir del texto ICY, que casi siempre viene como "Artista - Título".
     *
     * Si no hay guion no se inventa un reparto: se manda el texto entero como título y sin artista. Es peor
     * pista, pero mejor que partir por donde no toca y buscar la portada de un artista que no existe.
     */
    private suspend fun artworkFor(streamTitle: String): String? {
        val parts = streamTitle.split(" - ", limit = 2)
        val artist = parts.getOrNull(0)?.trim()?.takeIf { parts.size > 1 }
        val title = (if (parts.size > 1) parts[1] else parts[0]).trim()
        if (title.isEmpty()) return null
        return runCatching {
            CoverArt.resolve(artworkUri = null, artist = artist, title = title, size = 512)
        }.getOrNull()
    }

    private companion object {
        const val POLL_SECONDS = 30L
        const val IDLE_MILLIS = 1_000L
    }
}
