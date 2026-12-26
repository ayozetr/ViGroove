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
        if (_stations.value.any { normalise(it.streamUrl) == key }) return
        _stations.value = (_stations.value + station).sortedForDisplay()
        persist()
    }

    fun addAll(stations: List<RadioStation>): Int {
        val existing = _stations.value.mapTo(mutableSetOf()) { normalise(it.streamUrl) }
        val nuevas = stations.filter { existing.add(normalise(it.streamUrl)) }
        if (nuevas.isEmpty()) return 0
        _stations.value = (_stations.value + nuevas).sortedForDisplay()
        persist()
        resolvePlaylists(nuevas)
        return nuevas.size
    }

    fun update(station: RadioStation) {
        _stations.value = _stations.value
            .map { if (it.id == station.id) station else it }
            .sortedForDisplay()
        persist()
    }

    fun remove(id: String) {
        _stations.value = _stations.value.filterNot { it.id == id }
        persist()
    }

    /** Marca o desmarca una favorita; las favoritas suben al principio de la lista. */
    fun toggleFavorite(id: String) {
        val station = _stations.value.firstOrNull { it.id == id } ?: return
        update(station.copy(favorite = !station.favorite))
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
                if (real != station.streamUrl) update(station.copy(streamUrl = real))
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
    private fun persist() {
        val snapshot = _stations.value
        scope.launch { write(snapshot) }
    }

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
