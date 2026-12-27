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

/** Lo que se enseña de una lista en el coche. Al ponerla suena entera. */
internal const val BROWSER_LIST_LIMIT = 200

private const val DEFAULT_QUEUE_LIMIT = 50

@JvmInline
internal value class MediaId(val id: String) {
    companion object {
        val ROOT = MediaId("root")
        val SONGS = MediaId("songs")
        val PLAYLISTS = MediaId("playlists")
        val ALBUMS = MediaId("albums")
        val ARTISTS = MediaId("artists")

        val FAVORITES = MediaId("favorites")
        val OFFLINE = MediaId("offline")
        val TOP = MediaId("top")
        val LOCAL = MediaId("local")
        val RADIO = MediaId("radio")
        val SHUFFLE = MediaId("shuffle")

        /** Lo encontrado en YouTube al buscar: puede no estar en la biblioteca. */
        val SEARCH = MediaId("search")

        /** Dentro de una lista, en el sitio de la canción: `playlists/3/@shuffle`. */
        const val PLAY_ALL = "@play"
        const val SHUFFLE_ALL = "@shuffle"

        private val nested = setOf(PLAYLISTS, ALBUMS, ARTISTS)
        private val single = setOf(FAVORITES, OFFLINE, TOP, LOCAL)
    }

    /** La lista de canciones a la que pertenece: `playlists/3` en `playlists/3/abc`. */
    val list get() = when (folder) {
        in single -> folder
        in nested -> child?.let { folder / it.substringBefore('/') }
        else -> null
    }

    /** La canción dentro de [list], o qué hacer con todas. */
    val item get() = list?.let { id.removePrefix(it.id).removePrefix("/") }?.takeIf { it.isNotEmpty() }

    /** El vídeo de un resultado de búsqueda, o `null` si no lo es. */
    val searchResult get() = child.takeIf { folder == SEARCH }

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
    suspend fun resolve(mediaId: String): PlayRequest? {
        val id = MediaId(mediaId)

        return when (id.folder) {
            MediaId.SHUFFLE -> mostPlayed(BROWSER_SONG_LIMIT).shuffled().asRequest()
            MediaId.SONGS -> id.child?.let { mostPlayed(BROWSER_SONG_LIMIT).startingAt(it) }
            MediaId.RADIO -> id.child?.let { station(it) }
            else -> id.list?.let { resolveList(it, id.item) }
        }
    }

    private suspend fun resolveList(list: MediaId, item: String?): PlayRequest? {
        val songs = songs(list) ?: return null

        return when (item) {
            // Sin nada detrás es la lista tal cual: el coche puede guardar ids de antes de poder abrirlas.
            null -> if (list.folder in shuffledByDefault) songs.shuffled().asRequest() else songs.asRequest()

            MediaId.PLAY_ALL -> songs.asRequest()

            MediaId.SHUFFLE_ALL -> songs.shuffled().asRequest()

            else -> songs.startingAt(item)
        }
    }

    /** Las canciones de una lista, en su orden, o `null` si el id no es de ninguna. */
    suspend fun songs(list: MediaId): List<Song>? = when (list.folder) {
        MediaId.FAVORITES -> Database.favorites().first()

        MediaId.OFFLINE ->
            Database
                .songsWithContentLength()
                .first()
                .filter(isCached)
                .map(SongWithContentLength::song)

        MediaId.TOP -> top()

        MediaId.LOCAL ->
            Database
                .songs(
                    sortBy = OrderPreferences.localSongSortBy,
                    sortOrder = OrderPreferences.localSongSortOrder,
                    isLocal = true
                )
                .first()
                .filter { it.durationText != "0:00" }

        MediaId.PLAYLISTS ->
            list.child
                ?.toLongOrNull()
                ?.let { Database.playlistWithSongs(it).first() }
                ?.songs

        MediaId.ALBUMS -> list.child?.let { Database.albumSongs(it).first() }

        MediaId.ARTISTS -> list.child?.let { Database.artistSongs(it).first() }

        else -> null
    }

    private suspend fun List<Song>.startingAt(songId: String) =
        queueStartingAt(songs = this, songId = songId, stored = Database.song(songId).first())
            ?.let { (songs, index) -> songs.asRequest(index) }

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

    private val shuffledByDefault = setOf(MediaId.FAVORITES, MediaId.OFFLINE, MediaId.PLAYLISTS)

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
