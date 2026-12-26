package app.vigroove.android.service

import androidx.media3.common.MediaItem
import app.vigroove.android.Database
import app.vigroove.android.models.Song
import app.vigroove.android.models.SongWithContentLength
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.preferences.OrderPreferences
import app.vigroove.android.utils.asMediaItem
import kotlinx.coroutines.flow.first

/** Canciones de la carpeta "Canciones" del coche. */
internal const val BROWSER_SONG_LIMIT = 30

private const val DEFAULT_QUEUE_LIMIT = 50

@JvmInline
internal value class MediaId(val id: String) {
    companion object {
        val ROOT = MediaId("root")
        val SONGS = MediaId("songs")
        val PLAYLISTS = MediaId("playlists")
        val ALBUMS = MediaId("albums")

        val FAVORITES = MediaId("favorites")
        val OFFLINE = MediaId("offline")
        val TOP = MediaId("top")
        val LOCAL = MediaId("local")
        val RADIO = MediaId("radio")
        val SHUFFLE = MediaId("shuffle")
    }

    /** La carpeta: `songs` en `songs/abc`. */
    val folder get() = MediaId(id.substringBefore('/'))

    /** Lo que va detrás de la carpeta, o `null` si el id es el de la carpeta misma. */
    val child get() = id.substringAfter('/', "").takeIf { it.isNotEmpty() }

    operator fun div(other: String) = MediaId("$id/$other")
}

internal data class PlayRequest(val items: List<MediaItem>, val index: Int = 0)

/**
 * Convierte un id del navegador del coche en la cola que hay que poner.
 *
 * Sale siempre de la base de datos y no de la última lista que se enseñó: el coche guarda ids de una sesión a
 * otra, y tras reiniciarse el proceso esa lista ya no existe.
 */
internal class MediaIdResolver(private val isCached: (SongWithContentLength) -> Boolean) {
    @Suppress("CyclomaticComplexMethod")
    suspend fun resolve(mediaId: String): PlayRequest? {
        val id = MediaId(mediaId)

        return when (id.folder) {
            MediaId.SHUFFLE -> mostPlayed(BROWSER_SONG_LIMIT).shuffled().asRequest()

            MediaId.SONGS -> id.child?.let { songId ->
                queueStartingAt(
                    songs = mostPlayed(BROWSER_SONG_LIMIT),
                    songId = songId,
                    stored = Database.song(songId).first()
                )
            }?.let { (songs, index) -> songs.asRequest(index) }

            MediaId.FAVORITES -> Database.favorites().first().shuffled().asRequest()

            MediaId.OFFLINE ->
                Database
                    .songsWithContentLength()
                    .first()
                    .filter(isCached)
                    .map(SongWithContentLength::song)
                    .shuffled()
                    .asRequest()

            MediaId.TOP -> top().asRequest()

            MediaId.LOCAL ->
                Database
                    .songs(
                        sortBy = OrderPreferences.localSongSortBy,
                        sortOrder = OrderPreferences.localSongSortOrder,
                        isLocal = true
                    )
                    .first()
                    .filter { it.durationText != "0:00" }
                    .asRequest()

            MediaId.PLAYLISTS ->
                id.child
                    ?.toLongOrNull()
                    ?.let { Database.playlistWithSongs(it).first() }
                    ?.songs
                    ?.shuffled()
                    ?.asRequest()

            MediaId.ALBUMS -> id.child?.let { Database.albumSongs(it).first() }?.asRequest()

            MediaId.RADIO -> id.child?.let { station(it) }

            else -> null
        }
    }

    /** Qué poner cuando se pide música sin decir cuál ("pon música"): favoritas, o lo más escuchado. */
    suspend fun default(): PlayRequest =
        Database.favorites().first().shuffled().ifEmpty { mostPlayed(DEFAULT_QUEUE_LIMIT) }.asRequest()

    private suspend fun mostPlayed(limit: Int) = Database.songsByPlayTimeDesc(limit = limit).first()

    private suspend fun top(): List<Song> {
        val length = DataPreferences.topListLength
        val duration = DataPreferences.topListPeriod.duration ?: return mostPlayed(length)

        return Database.trending(limit = length, period = duration.inWholeMilliseconds).first()
    }

    /** Se pone la lista entera para que "siguiente" en el volante salte de emisora en emisora. */
    private suspend fun station(id: String): PlayRequest? {
        RadioLibrary.awaitLoaded()
        val stations = RadioLibrary.stations.value
        val index = stations.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return null

        return PlayRequest(items = stations.map { it.asMediaItem() }, index = index)
    }

    private fun List<Song>.asRequest(index: Int = 0) = PlayRequest(items = map(Song::asMediaItem), index = index)
}

/**
 * La lista y la posición de [songId] en ella. Si ya no está en la lista (el orden por tiempo escuchado cambia
 * solo), suena la canción guardada y detrás el resto; si tampoco está guardada, `null`: mejor nada que otra.
 */
internal fun queueStartingAt(songs: List<Song>, songId: String, stored: Song?): Pair<List<Song>, Int>? {
    val index = songs.indexOfFirst { it.id == songId }

    return when {
        index >= 0 -> songs to index
        stored != null -> (listOf(stored) + songs) to 0
        else -> null
    }
}
