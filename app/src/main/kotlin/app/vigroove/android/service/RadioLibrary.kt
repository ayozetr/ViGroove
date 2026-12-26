package app.vigroove.android.service

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.radioStationFromTsv
import app.vigroove.core.data.sortedForDisplay
import app.vigroove.core.data.toTsvLine
import app.vigroove.providers.radiobrowser.RadioMetadata
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Emisoras del usuario en Android, en el mismo `radios.tsv` (formato compartido con el escritorio) pero en
 * el almacenamiento privado de la app.
 *
 * Fuera de Room a propósito, por lo mismo que en escritorio: el esquema va por la versión 1 sin ninguna
 * migración declarada, y una emisora no encaja en `Song` (sin duración, sin álbum, fuera de playlists y del
 * historial). Aquí son unas decenas de líneas; no hace falta una base de datos.
 *
 * `init(context)` lo llama la aplicación al arrancar: este objeto no puede guardarse un `Context` propio
 * sin filtrarlo, así que se queda solo con el fichero ya resuelto.
 */
// Es un almacén: cada función es una operación sobre la lista, y partirlo solo repartiría el mismo
// estado entre dos sitios.
@Suppress("TooManyFunctions")
object RadioLibrary {
    // Igual que en escritorio: mutar es inmediato en memoria, guardar va a IO. Las llamadas salen de
    // callbacks de UI, y en Android escribir en el hilo principal es de las cosas que más se notan.
    //
    // `Dispatchers.IO` fijo y no inyectado: esto es un `object` sin ciclo de vida ni tests que sustituirlo,
    // igual que el resto de scopes de los servicios de la app.
    @Suppress("InjectDispatcher")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var file: File? = null

    /** Avisos de "hay cambios". Con uno pendiente basta: se guarda siempre la lista del momento. */
    private val pendingWrites = Channel<Unit>(Channel.CONFLATED)
    private val loaded = CompletableDeferred<Unit>()

    private val _stations = MutableStateFlow<List<RadioStation>>(emptyList())
    val stations: StateFlow<List<RadioStation>> = _stations.asStateFlow()

    /** Se llama una vez al arrancar. Idempotente: repetirlo no recarga ni duplica. */
    fun init(context: Context) {
        if (file != null) return
        file = File(context.applicationContext.filesDir, "radios.tsv")
        // La lectura también va a IO: esto se llama desde `Application.onCreate`, y ahí el hilo principal
        // es el que decide lo rápido que arranca la app. Android Auto puede preguntar antes de que termine
        // y ver la lista vacía; por eso el navegador del coche se reconstruye cuando cambia (ver `stations`).
        //
        // La misma corrutina guarda después, de una en una: dos escrituras a la vez pisaban el mismo temporal
        // y podía ganar la más vieja.
        scope.launch {
            val saved = load()
            _stations.update { added -> mergeStations(saved, added) }
            loaded.complete(Unit)

            pendingWrites.consumeEach { file?.let { target -> write(target, _stations.value) } }
        }
    }

    /** Espera a que la lista guardada esté leída: justo tras arrancar, vacía no quiere decir que no haya. */
    suspend fun awaitLoaded() = loaded.await()

    fun byPlayableId(playableId: String): RadioStation? =
        _stations.value.firstOrNull { it.playableId == playableId }

    fun addAll(stations: List<RadioStation>): Int {
        var nuevas = emptyList<RadioStation>()
        _stations.update { current ->
            val existing = current.mapTo(mutableSetOf()) { normaliseUrl(it.streamUrl) }
            nuevas = stations.filter { existing.add(normaliseUrl(it.streamUrl)) }
            (current + nuevas).sortedForDisplay()
        }
        if (nuevas.isEmpty()) return 0
        persist()
        resolvePlaylists(nuevas)
        return nuevas.size
    }

    /**
     * Guarda lo que se edita a mano: nombre y portada. El resto se deja como esté AHORA en la lista, que la
     * dirección o el favorito han podido cambiar con el diálogo abierto.
     */
    fun update(station: RadioStation) = change(station.id) {
        it.copy(name = station.name, imageUrl = station.imageUrl)
    }

    /** Cambia la dirección, si sigue siendo la que se dio por mala. */
    fun updateStreamUrl(id: String, from: String, to: String) = change(id) {
        if (it.streamUrl == from) it.copy(streamUrl = to) else it
    }

    private fun change(id: String, transform: (RadioStation) -> RadioStation) {
        _stations.update { stations ->
            stations.map { if (it.id == id) transform(it) else it }.sortedForDisplay()
        }
        persist()
    }

    /** Marca o desmarca una favorita. Reordena la lista, y con ella la del coche. */
    fun toggleFavorite(id: String) = change(id) { it.copy(favorite = !it.favorite) }

    fun remove(id: String) {
        _stations.update { stations -> stations.filterNot { it.id == id } }
        persist()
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

    /** Nombre provisional cuando no se da ninguno: el host de la URL. */
    fun hostOf(url: String): String =
        runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url

    private fun persist() {
        pendingWrites.trySend(Unit)
    }

    /**
     * Escritura atómica: a un temporal y luego `renameTo`. Escribir encima del bueno deja la lista
     * truncada si el sistema mata el proceso a media escritura — y en Android eso pasa constantemente.
     */
    private fun write(target: File, stations: List<RadioStation>) {
        runCatching {
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(stations.joinToString("\n") { it.toTsvLine() })
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    /** Carga defensiva: una línea rota se descarta ella sola, no se pierde el fichero. */
    private fun load(): List<RadioStation> = runCatching {
        val source = file ?: return emptyList()
        if (!source.exists()) return emptyList()
        source.readLines().mapNotNull { radioStationFromTsv(it, ::hostOf) }
    }.getOrDefault(emptyList())
}

private fun normaliseUrl(url: String) = url.trim().trimEnd('/').lowercase()

/** Las guardadas más las que se añadieron antes de terminar de leerlas, sin repetir dirección. */
internal fun mergeStations(saved: List<RadioStation>, added: List<RadioStation>): List<RadioStation> {
    val known = saved.mapTo(mutableSetOf()) { normaliseUrl(it.streamUrl) }
    return (saved + added.filter { known.add(normaliseUrl(it.streamUrl)) }).sortedForDisplay()
}

/**
 * La emisora como `MediaItem` de Media3.
 *
 * El `mediaId` es `radio:<url>`, que es lo que mira el resolver para pasarle la URL a ExoPlayer sin tocar
 * Innertube. La duración se deja sin poner: es un directo, y anunciar una duración falsa haría que la barra
 * de progreso —en el móvil y en el coche— dibujara un final que no existe.
 */
fun RadioStation.asMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(playableId)
    // La URI es la URL REAL, no el `radio:<url>` del mediaId. ExoPlayer deduce de ella qué tipo de medio
    // es (`Util.inferContentType`), y con un esquema inventado delante no ve el `.m3u8` del final: elegía
    // extractor progresivo para un HLS y moría con "error de reproducción desconocido".
    //
    // Las canciones sí usan su id como URI, pero ahí siempre es progresivo y da igual; una radio puede ser
    // HLS o MP3, y hay que dejar que lo distinga.
    .setUri(streamUrl)
    // El `key` de la caché sí conserva el prefijo: es lo que mira `isLiveRadio` para NO cachear el directo.
    .setCustomCacheKey(playableId)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(tags)
            .setArtworkUri(imageUrl?.let(Uri::parse))
            .build()
    )
    .build()
