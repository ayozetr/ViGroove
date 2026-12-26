package app.vigroove.android.utils

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import app.vigroove.android.Database
import app.vigroove.android.models.Song
import app.vigroove.android.service.LOCAL_KEY_PREFIX
import app.vigroove.core.data.isRadio
import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.deezer.requests.findCover
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Lo que se sabe de una canción para elegirle portada. */
data class CoverRequest(
    val id: String,
    val artworkUri: String?,
    val artist: String?,
    val title: String?,
    val albumTitle: String? = null
)

/** [settled] es falso si no se pudo preguntar (sin red): [url] vale por ahora, pero hay que volver a intentarlo. */
data class Cover(val url: String?, val settled: Boolean)

val MediaItem.coverRequest
    get() = CoverRequest(
        id = mediaId,
        artworkUri = mediaMetadata.artworkUri?.toString(),
        artist = mediaMetadata.artist?.toString(),
        title = mediaMetadata.title?.toString(),
        albumTitle = mediaMetadata.albumTitle?.toString()
    )

val Song.coverRequest
    get() = CoverRequest(id = id, artworkUri = thumbnailUrl, artist = artistsText, title = title)

/**
 * La portada de cada canción, la misma para el reproductor, las listas, la notificación y Android Auto.
 *
 * 1. **La propia, si se puede pedir en grande** (YouTube Music): es la de SU disco, así que siempre acierta.
 * 2. **La que ya se eligió otra vez** ([CoverStore]).
 * 3. **La de su álbum en Deezer**, o por artista y título si no se conoce el álbum.
 * 4. **El fotograma del vídeo** en el mayor tamaño que tenga.
 */
object CoverArt {
    private val store = CoverStore()
    private val loaded = CompletableDeferred<Unit>()
    private val pendingWrites = Channel<Pair<String, String>>(Channel.UNLIMITED)

    @Suppress("InjectDispatcher")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(context: Context) {
        scope.launch {
            val file = File(context.applicationContext.cacheDir, "covers.tsv")
            runCatching { store.load(file) }.onFailure { Log.w(TAG, "Couldn't read the saved covers", it) }
            loaded.complete(Unit)

            pendingWrites.consumeEach { (id, url) ->
                runCatching { store.append(file, id, url) }.onFailure { Log.w(TAG, "Couldn't save a cover", it) }
            }
        }
    }

    /** La mejor que se conoce ya, sin esperar a nadie. */
    fun known(request: CoverRequest, size: Int): String? {
        val own = request.artworkUri?.thumbnail(size)
        return if (own != request.artworkUri) own else store[request.id]?.deezerCover(size) ?: own
    }

    /** ¿Queda algo por buscar, o [known] ya es la definitiva? */
    fun needsLookup(request: CoverRequest) = isSearchable(request) && store[request.id] == null

    suspend fun forSong(request: CoverRequest, size: Int): Cover {
        loaded.await()
        if (!needsLookup(request)) return Cover(known(request, size), settled = true)

        @Suppress("InjectDispatcher")
        val found = withContext(Dispatchers.IO) { search(request) }
        found.getOrNull()?.let { url ->
            if (store.put(request.id, url).second) pendingWrites.trySend(request.id to url)
        }
        return Cover(known(request, size), settled = found.isSuccess)
    }

    /** Por artista y título, para lo que no es una canción de la biblioteca (lo que anuncia una radio). */
    suspend fun search(artist: String?, title: String?): String? =
        Deezer.findCover(artist = artist, title = title).getOrNull()

    private suspend fun search(request: CoverRequest): Result<String?> {
        val album = runCatching { Database.albumOfSong(request.id) }.getOrNull()

        return Deezer.findCover(
            artist = request.artist,
            title = request.title,
            albumArtist = album?.authorsText ?: request.artist,
            albumTitle = album?.title ?: request.albumTitle
        ).mapCatching { it ?: request.artworkUri?.let(::largestFrame) }
    }

    /** El fotograma del vídeo a 1280×720 si existe; si no, el que había. */
    private fun largestFrame(url: String): String {
        val id = videoIdOfFrame(url) ?: return url
        val large = "https://i.ytimg.com/vi/$id/maxresdefault.jpg"
        val connection = URL(large).openConnection() as HttpURLConnection

        return try {
            connection.requestMethod = "HEAD"
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> large
                HttpURLConnection.HTTP_NOT_FOUND -> url
                else -> throw IOException("Unexpected response ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    private const val TAG = "CoverArt"
    private const val TIMEOUT = 8_000
}

/** ¿Tiene sentido buscarle otra? No a lo local, ni a una emisora, ni a lo que ya se puede pedir en grande. */
internal fun isSearchable(request: CoverRequest): Boolean {
    if (request.id.isRadio() || request.id.startsWith(LOCAL_KEY_PREFIX)) return false

    val artwork = request.artworkUri ?: return true
    return artwork.startsWith("http") && artwork.resized(1) == artwork
}

internal fun videoIdOfFrame(url: String) = FRAME.find(url)?.groupValues?.get(1)

/** Las de Deezer se guardan a 1000×1000; para una lista basta con mucho menos. */
internal fun String.deezerCover(size: Int) =
    if (size < DEEZER_SIZE && "dzcdn.net/images/cover/" in this)
        replace("/${DEEZER_SIZE}x$DEEZER_SIZE-", "/${size}x$size-")
    else this

private const val DEEZER_SIZE = 1000
private val FRAME = Regex("""^https://i\d*\.ytimg\.com/vi(?:_webp)?/([\w-]{11})/""")
