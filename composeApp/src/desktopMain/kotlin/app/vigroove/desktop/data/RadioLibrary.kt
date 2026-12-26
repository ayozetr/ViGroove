package app.vigroove.desktop.data

import app.vigroove.core.data.AppDirs
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.radioStationFromTsv
import app.vigroove.core.data.sortedForDisplay
import app.vigroove.core.data.toTsvLine
import app.vigroove.player.PlayableItem
import app.vigroove.providers.radiobrowser.RadioMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** La emisora, tal y como la consume el reproductor de escritorio. */
fun RadioStation.toPlayable() = PlayableItem(
    id = playableId,
    title = name,
    artist = tags?.takeIf { it.isNotBlank() },
    artworkUrl = imageUrl,
    durationText = null
)

/**
 * Emisoras del usuario, guardadas en un TSV propio **fuera de la base de datos**.
 *
 * Room se queda al margen a propósito: el esquema va por la versión 1 y el proyecto **no tiene ni una
 * migración declarada**, así que añadir una entidad obligaría a versionar, migrar y además retocar el
 * validador del restaurador de backups (que hoy exige versión exacta y rechazaría cualquier copia
 * anterior). Demasiado riesgo sobre la biblioteca del usuario para una lista de unas decenas de líneas.
 *
 * Y una emisora tampoco encaja en `Song`: sin duración, sin álbum, sin artista, fuera de playlists y del
 * historial. Meterla ahí repetiría lo que ya arrastran los `local:`, que obligan a colar un
 * `id NOT LIKE 'local:%'` en una consulta tras otra.
 *
 * Formato, una emisora por línea (mismo espíritu que `queue.tsv`):
 *
 *     id \t nombre \t streamUrl \t imageUrl \t tags \t country \t addedAt
 */
// Es un almacén: cada función es una operación sobre la lista, y partirlo solo repartiría el mismo
// estado entre dos sitios.
@Suppress("TooManyFunctions")
object RadioLibrary {
    private val file: File by lazy { File(AppDirs.data, "radios.tsv") }

    // Las escrituras van a IO. Todas las llamadas de mutación salen de un `onClick`, así que guardar aquí
    // mismo sería escribir un fichero en el hilo de UI — exactamente lo que se acaba de quitar de las
    // preferencias y del vaciado de caché. El estado en memoria sí se actualiza al instante: la lista
    // responde ya, y el disco va detrás.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val writeLock = Any()

    /** Hay cambios en memoria que aún no están en disco. */
    @Volatile private var dirty = false

    private val _stations = MutableStateFlow<List<RadioStation>>(emptyList())
    val stations: StateFlow<List<RadioStation>> = _stations.asStateFlow()

    init {
        _stations.value = load().sortedForDisplay()
    }

    /** Emisora por su id de reproducción (`radio:<url>`), para saber qué suena. */
    fun byPlayableId(playableId: String): RadioStation? =
        _stations.value.firstOrNull { it.playableId == playableId }

    fun add(station: RadioStation) {
        // Se descarta la duplicada por URL: añadir dos veces la misma emisora no aporta nada y ensucia la
        // lista. Se compara sin distinguir mayúsculas ni la barra final, que es como la gente las pega.
        val key = normalise(station.streamUrl)
        mutate { list -> if (list.any { normalise(it.streamUrl) == key }) list else list + station }
    }

    fun addAll(stations: List<RadioStation>): Int {
        var nuevas = emptyList<RadioStation>()
        mutate { list ->
            val existing = list.mapTo(mutableSetOf()) { normalise(it.streamUrl) }
            nuevas = stations.filter { existing.add(normalise(it.streamUrl)) }
            list + nuevas
        }
        if (nuevas.isNotEmpty()) resolvePlaylists(nuevas)
        return nuevas.size
    }

    fun update(station: RadioStation) {
        mutate { list -> list.map { if (it.id == station.id) station else it } }
        // Al editarla también se puede pegar un `.pls`; si la URL no es una lista, esto no hace nada.
        resolvePlaylists(listOf(station))
    }

    fun remove(id: String) = mutate { list -> list.filterNot { it.id == id } }

    /** Marca o desmarca una favorita; las favoritas suben al principio de la lista. */
    fun toggleFavorite(id: String) = mutate { list ->
        list.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
    }

    /**
     * Cambia SOLO la URL, y solo si sigue siendo [from]: quien llama viene de una petición de red, y
     * entretanto el usuario puede haber renombrado, marcado, editado o borrado la emisora.
     *
     * Devuelve la emisora ya cambiada, o `null` si no se ha tocado.
     */
    fun updateStreamUrl(id: String, from: String, to: String): RadioStation? {
        var updated: RadioStation? = null
        mutate { list ->
            list.map { station ->
                if (station.id == id && station.streamUrl == from) station.copy(streamUrl = to).also { updated = it }
                else station
            }
        }
        return updated
    }

    /** Único camino para cambiar la lista: lee y escribe sobre el estado actual, sin pisar otro cambio. */
    private fun mutate(change: (List<RadioStation>) -> List<RadioStation>) {
        synchronized(this) {
            val before = _stations.value
            val after = change(before).sortedForDisplay()
            if (after == before) return
            _stations.value = after
            dirty = true
        }
        scope.launch { flush() }
    }

    /**
     * Guarda lo que haya pendiente. De uno en uno y leyendo la lista YA dentro del candado: con una copia por
     * escritura, la más vieja podía acabar la última y deshacer un cambio. Lo llama también el cierre.
     */
    fun flush() {
        synchronized(writeLock) {
            if (!dirty) return
            dirty = false
            write(_stations.value)
        }
    }

    /**
     * Cambia la URL por la del stream real cuando lo que se añadió era un `.pls`/`.m3u`.
     *
     * En segundo plano y después de guardar: la emisora aparece en la lista al instante, y si la
     * resolución tarda o falla se queda con la URL que puso el usuario. Ver `RadioMetadata.resolvePlaylist`.
     */
    private fun resolvePlaylists(stations: List<RadioStation>) {
        scope.launch {
            stations.forEach { station ->
                val real = RadioMetadata.resolvePlaylist(station.streamUrl)
                if (real != station.streamUrl) updateStreamUrl(station.id, from = station.streamUrl, to = real)
            }
        }
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun normalise(url: String) = url.trim().trimEnd('/').lowercase()

    /**
     * Escritura ATÓMICA (temp + move), como `QueuePersistence`: escribir encima del fichero bueno deja una
     * lista truncada si el proceso muere a media escritura, y una lista de emisoras a medias no se nota
     * hasta que faltan.
     */
    private fun write(stations: List<RadioStation>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = Files.createTempFile(file.parentFile.toPath(), "radios", ".tmp")
            try {
                tmp.toFile().writeText(stations.joinToString("\n") { it.toTsvLine() })
                runCatching {
                    Files.move(
                        tmp,
                        file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }.getOrElse {
                    Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
    }

    /** Carga defensiva: una línea rota se descarta ella sola, no se pierde el fichero entero. */
    private fun load(): List<RadioStation> = runCatching {
        if (!file.exists()) return emptyList()
        file.readLines().mapNotNull { radioStationFromTsv(it, ::hostOf) }
    }.getOrDefault(emptyList())

    /** Nombre provisional cuando el usuario no da ninguno: el host de la URL. */
    fun hostOf(url: String): String = runCatching {
        URI(url).host?.removePrefix("www.") ?: url
    }.getOrNull() ?: url
}
