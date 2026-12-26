package app.vigroove.player

import app.vigroove.core.data.RADIO_KEY_PREFIX
import app.vigroove.core.data.isRadio
import app.vigroove.desktop.data.RadioLibrary
import app.vigroove.desktop.data.RadioPreferences
import app.vigroove.providers.radiobrowser.RadioBrowser
import app.vigroove.providers.radiobrowser.RadioMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Qué suena ahora en la emisora en curso, y su carátula.
 *
 * Los metadatos ICY se sondean cada [POLL_SECONDS] mientras haya una radio sonando. No se mantiene una
 * segunda conexión abierta a propósito: cada sondeo abre, lee ~16 KB y cierra, lo que evita duplicar el
 * ancho de banda y no deja al servidor con dos conexiones por oyente (muchos limitan por IP).
 *
 * La **carátula** se busca con el mismo `CoverArt` que usa el resto de la app, así que sale la portada real
 * del tema. Va detrás de un ajuste: pedirla implica contarle a Deezer lo que estás escuchando, el mismo
 * problema de privacidad que ya tiene `fetchLocalCovers`.
 */
object RadioNowPlaying {
    private const val POLL_SECONDS = 30L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _title = MutableStateFlow<String?>(null)

    /** "Artista - Título" de lo que suena, o `null` si no hay radio o la emisora no manda metadatos. */
    val title: StateFlow<String?> = _title.asStateFlow()

    private val _artwork = MutableStateFlow<String?>(null)

    /** Carátula del tema en directo, o `null`. La imagen de la emisora la pone la UI si esto es null. */
    val artwork: StateFlow<String?> = _artwork.asStateFlow()

    /**
     * Empieza (o para) el sondeo según lo que esté sonando.
     *
     * Llamarlo con algo que no sea una radio limpia el estado: si no, al pasar de una emisora a una canción
     * se quedaría colgado el último título en la interfaz.
     */
    fun track(playableId: String?, isPlaying: () -> Boolean = { true }) {
        synchronized(this) {
            job?.cancel()
            _title.value = null
            _artwork.value = null
        }
        if (playableId == null || !playableId.isRadio()) return

        val url = playableId.removePrefix(RADIO_KEY_PREFIX)

        // Aviso al directorio de que esta emisora se ha puesto. Lo pide su política a cambio de dejar usar
        // la API sin clave, y es lo que alimenta el `clickcount` con el que se ordenan las búsquedas: si
        // nadie lo manda, el ranking se degrada para todo el mundo. Solo aplica a las que vinieron de ahí.
        RadioLibrary.byPlayableId(playableId)?.directoryId?.let { id ->
            scope.launch { runCatching { RadioBrowser.reportPlay(id) } }
        }

        job = scope.launch {
            while (isActive) {
                // En pausa no se sondea: sería tráfico (y una conexión al servidor) cada 30 s para saber
                // qué suena en algo que no está sonando.
                if (!isPlaying()) {
                    delay(POLL_SECONDS * 1000)
                    continue
                }
                val now = runCatching { RadioMetadata.nowPlaying(url) }.getOrNull()
                // La lectura es bloqueante y no se entera de la cancelación: sin volver a mirarla, el título
                // de la emisora anterior aparecía en la que se acababa de poner.
                val changed = publish { (now != _title.value).also { _title.value = now } }
                if (changed) {
                    val cover = now?.let { resolveArtwork(it) }
                    publish { _artwork.value = cover }
                }
                delay(POLL_SECONDS * 1000)
            }
        }
    }

    /** Publica solo si esta corrutina sigue vigente; el candado es el mismo con el que [track] la cancela. */
    private suspend fun <T> publish(block: () -> T): T {
        val context = currentCoroutineContext()
        return synchronized(this) {
            context.ensureActive()
            block()
        }
    }

    /**
     * Carátula del tema a partir del texto ICY, que casi siempre viene como "Artista - Título".
     *
     * Si no hay guion no se inventa un reparto: se manda el texto entero como título y sin artista, que es
     * peor pista pero mejor que partir por donde no toca.
     */
    private suspend fun resolveArtwork(streamTitle: String): String? {
        if (!RadioPreferences.fetchLiveCovers) return null
        val parts = streamTitle.split(" - ", limit = 2)
        val artist = parts.getOrNull(0)?.trim()?.takeIf { parts.size > 1 }
        val title = (if (parts.size > 1) parts[1] else parts[0]).trim()
        if (title.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            runCatching { CoverArt.forItem(id = "", artist = artist, title = title, artworkUrl = null) }
                .getOrNull()
        }
    }
}
