package app.vigroove.android.service

import android.util.LruCache
import app.vigroove.android.utils.YouTubeDLResponse
import app.vigroove.providers.innertube.models.PlayerResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/** Lo que contestan YouTube y yt-dlp sobre una canción. */
typealias FoundAudio = Pair<PlayerResponse?, Result<YouTubeDLResponse>>

private const val MAX_STARTS = 16

/**
 * Para que una canción suene nada más tocarla. [findStart] dice en un segundo dónde está el principio, y mientras
 * suena se busca con [findWhole], que tarda bastante más, dónde está entera.
 */
@Suppress("InjectDispatcher")
class QuickStarts<T>(
    private val findStart: suspend (id: String) -> YouTubeDLResponse,
    private val findWhole: suspend (id: String) -> T
) {
    class Start<T>(val file: YouTubeDLResponse, val whole: Deferred<T>)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val starts = LruCache<String, Start<T>>(MAX_STARTS)

    /** El principio de una canción, una sola vez: si se vuelve a pedir es que no valió, y toca esperar a la entera. */
    fun start(id: String): YouTubeDLResponse? {
        if (starts[id] != null) return null

        val file = runCatching { runBlocking(Dispatchers.IO) { findStart(id) } }
            .onFailure { if (it is InterruptedException) throw it else it.printStackTrace() }
            .getOrNull()
            ?.takeIf { it.id == id && it.url != null }
            ?: return null

        starts.put(id, Start(file = file, whole = scope.async { findWhole(id) }))
        return file
    }

    /** Lo que [start] dejó buscándose, si es que empezó. Ya no se vuelve a dar. */
    fun take(id: String): Start<T>? = starts.remove(id)
}
