package app.vigroove.android.sync

import app.vigroove.android.Database
import app.vigroove.android.internal
import app.vigroove.android.models.Event
import app.vigroove.android.models.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Callable

/**
 * Capa de sincronización del historial entre dispositivos, agnóstica del almacenamiento.
 *
 * El historial de ViGroove es un conjunto de `Event` **append-only** (nunca se editan). Sincronizar =
 * **unir** los eventos de todos los dispositivos, deduplicando por `(songId, timestamp)`. No hay
 * servidor ni estado global: cada dispositivo exporta su snapshot y funde el de los demás, así que la
 * operación es conmutativa e idempotente (fusionar dos veces el mismo fichero no cambia nada).
 *
 * Esta clase solo mueve bytes: [export] escribe el snapshot y [merge] funde uno entrante. El backend
 * (fichero local vía SAF hoy; Google Drive `appDataFolder` oculto cuando el repo sea público y haya
 * OAuth publicado) solo tiene que entregar/recibir el stream — no necesita saber nada de la BD.
 */
object HistorySync {
    const val VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true // tolera snapshots de versiones futuras con campos nuevos
        encodeDefaults = true
    }

    @Serializable
    private data class Snapshot(
        val version: Int = VERSION,
        val songs: List<SyncSong> = emptyList(),
        val events: List<SyncEvent> = emptyList()
    )

    // Solo lo que hace falta para reconstruir el historial en otro dispositivo: la identidad de la canción
    // (para respetar la FK y poder mostrarla en historial/quick picks) y el evento. NO se sincronizan
    // likes, playlists ni `totalPlayTimeMs`: esto es sync del historial, no de la biblioteca entera.
    @Serializable
    private data class SyncSong(
        val id: String,
        val title: String,
        val artistsText: String? = null,
        val durationText: String? = null,
        val thumbnailUrl: String? = null,
        val explicit: Boolean = false
    )

    @Serializable
    private data class SyncEvent(
        val songId: String,
        val timestamp: Long,
        val playTime: Long,
        val device: String? = null
    )

    data class MergeResult(
        val newEvents: Int,
        val newSongs: Int,
        val totalIncoming: Int
    )

    /**
     * Vuelca el historial local (eventos + las canciones que referencian) a [out] como JSON.
     * Bloqueante: llámalo desde un hilo de IO (`query { }` o `Dispatchers.IO`), nunca desde el hilo UI.
     */
    fun export(out: OutputStream) {
        val rows = Database.allEventsForSync()
        val songs = rows.asSequence()
            .map { it.song }
            .distinctBy { it.id }
            .map { it.toSync() }
            .toList()
        val events = rows.map { it.event.toSync() }
        out.bufferedWriter().use { writer ->
            writer.write(json.encodeToString(Snapshot.serializer(), Snapshot(songs = songs, events = events)))
        }
    }

    /**
     * Funde un snapshot entrante en la BD local: inserta las canciones que falten y los eventos que no
     * existan ya (dedup por `songId + timestamp`). Nunca borra ni edita nada — es puramente aditivo.
     * Todo dentro de una transacción (un solo commit, atómico). Bloqueante, igual que [export].
     */
    fun merge(input: InputStream): MergeResult {
        val text = input.bufferedReader().use { it.readText() }
        val snapshot = json.decodeFromString(Snapshot.serializer(), text)
        val songById = snapshot.songs.associateBy { it.id }

        // runInTransaction (síncrono, sobre el hilo llamante) para que los contadores sean fiables y las
        // lecturas de eventExists vean lo ya insertado en esta misma tanda (dedup también intra-snapshot).
        return Database.internal.runInTransaction(
            Callable {
                var newSongs = 0
                var newEvents = 0
                snapshot.events.forEach { e ->
                    if (Database.eventExists(e.songId, e.timestamp)) return@forEach
                    // Inserta primero la canción referenciada (IGNORE si ya existe) para que la FK aguante.
                    songById[e.songId]?.let { s ->
                        if (Database.insert(s.toSong()) != -1L) newSongs++
                    }
                    Database.insert(e.toEvent())
                    newEvents++
                }
                MergeResult(
                    newEvents = newEvents,
                    newSongs = newSongs,
                    totalIncoming = snapshot.events.size
                )
            }
        )
    }

    private fun Song.toSync() = SyncSong(
        id = id,
        title = title,
        artistsText = artistsText,
        durationText = durationText,
        thumbnailUrl = thumbnailUrl,
        explicit = explicit
    )

    private fun SyncSong.toSong() = Song(
        id = id,
        title = title,
        artistsText = artistsText,
        durationText = durationText,
        thumbnailUrl = thumbnailUrl,
        explicit = explicit
    )

    private fun Event.toSync() = SyncEvent(
        songId = songId,
        timestamp = timestamp,
        playTime = playTime,
        device = device
    )

    private fun SyncEvent.toEvent() = Event(
        songId = songId,
        timestamp = timestamp,
        playTime = playTime,
        device = device
    )
}
