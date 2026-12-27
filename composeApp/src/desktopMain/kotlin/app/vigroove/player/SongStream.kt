package app.vigroove.player

import uk.co.caprica.vlcj.media.callback.seekable.SeekableCallbackMedia
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Trozo de audio que se pide de una vez: unos 15 segundos. YouTube sirve despacio los de más de 10 MB. */
internal const val CHUNK_SIZE = 256 * 1024
private const val CHUNKS_AHEAD = 4
private const val CHUNKS_KEPT = 12

/** El servidor no da esos bytes desde esa dirección: insistir no sirve, hace falta otra. */
internal class ForbiddenException : IOException("HTTP 403")

/**
 * El audio de una canción de YouTube, a trozos. Suena desde la dirección de [findStart], que llega enseguida pero de la
 * que YouTube solo da el principio, mientras [findWhole] busca la buena. Ver `docs/playback.md`.
 */
internal class SongStream(
    findStart: (() -> FoundAudio)?,
    private val findWhole: () -> FoundAudio,
    private val fetchBytes: (url: String, first: Long, last: Long) -> ByteArray = ::fetchRange,
    private val executor: Executor = threads,
    private val retryWaitMs: Long = 1000
) {
    private val start = findStart?.let { CompletableFuture.supplyAsync(it, executor) }
    private var whole = CompletableFuture.supplyAsync(findWhole, executor)
    private val chunks = LinkedHashMap<Long, CompletableFuture<ByteArray>>()

    @Volatile private var closed = false

    /** No se ha podido leer un trozo: lo que VLC toma por el final de la canción no lo es. */
    @Volatile var failed = false
        private set

    var size = 0L
        private set

    /** Espera al primer trozo. Lanza una excepción si no hay forma de tenerlo. */
    fun open() {
        chunk(0).await()
        size = known().size
    }

    /** Va pidiendo lo que hay más o menos en esa [fraction] de la canción. Solo después de [open]. */
    fun preload(fraction: Double) {
        chunk((size * fraction.coerceIn(0.0, 1.0)).toLong().coerceAtMost(size - 1) / CHUNK_SIZE)
    }

    /** Si no se encontró dónde está el audio, no se vuelve a buscar: hace falta otro. */
    fun isUsable() = synchronized(this) { !closed && !whole.isCompletedExceptionally }

    /** Copia en [buffer] lo que haya desde [position]. Devuelve cuánto, o -1 si no hay más. */
    fun read(position: Long, buffer: ByteArray, length: Int): Int {
        if (position >= size) return -1
        val index = position / CHUNK_SIZE
        val bytes = try {
            chunk(index).await()
        } catch (_: IOException) {
            failed = !closed
            return -1
        }
        val last = (size - 1) / CHUNK_SIZE
        for (next in index + 1..minOf(index + CHUNKS_AHEAD, last)) chunk(next)

        val offset = (position % CHUNK_SIZE).toInt()
        val count = minOf(length, bytes.size - offset)
        if (count <= 0) return -1
        bytes.copyInto(buffer, 0, offset, offset + count)
        return count
    }

    /** Suelta a quien esté esperando un trozo. */
    fun close() = synchronized(chunks) {
        closed = true
        chunks.values.forEach { it.cancel(true) }
        chunks.clear()
    }

    private fun chunk(index: Long): CompletableFuture<ByteArray> = synchronized(chunks) {
        if (closed) return CompletableFuture.failedFuture(CancellationException())
        chunks[index]?.takeUnless { it.isCompletedExceptionally }?.let { return it }
        chunks.remove(index)
        // Los más lejanos del que se pide, para que saltar adelante y atrás no los acumule.
        while (chunks.size >= CHUNKS_KEPT) {
            val farthest = chunks.keys.maxBy { kotlin.math.abs(it - index) }
            chunks.remove(farthest)?.cancel(true)
        }
        CompletableFuture.supplyAsync({ load(index) }, executor).also { chunks[index] = it }
    }

    private fun load(index: Long): ByteArray {
        repeat(RETRIES) { attempt ->
            try {
                return loadOnce(index)
            } catch (e: IOException) {
                if (closed || e is ForbiddenException || attempt == RETRIES - 1) throw e
                Thread.sleep(retryWaitMs * (attempt + 1))
            }
        }
        error("No se llega aquí")
    }

    private fun loadOnce(index: Long): ByteArray {
        val quick = start?.let { runCatching { it.await() }.getOrNull() }
        if (quick != null && synchronized(this) { !whole.isDone || whole.isCompletedExceptionally }) {
            try {
                return fetch(quick, index)
            } catch (_: ForbiddenException) {
                // Hasta aquí llegaba el principio.
            }
        }
        val searched = synchronized(this) { whole }
        val found = searched.await()
        if (quick != null && !quick.isSameFile(found)) {
            // Lo ya leído es de otro archivo: se deja fallar y la siguiente carga empieza de cero.
            throw ForbiddenException()
        }
        return try {
            fetch(found, index)
        } catch (_: ForbiddenException) {
            // Las direcciones caducan a las pocas horas: tras una pausa larga hace falta otra.
            fetch(searchAgain(searched).await(), index)
        }
    }

    private fun searchAgain(expired: CompletableFuture<FoundAudio>) = synchronized(this) {
        if (whole === expired) whole = CompletableFuture.supplyAsync(findWhole, executor)
        whole
    }

    private fun fetch(audio: FoundAudio, index: Long): ByteArray {
        val first = index * CHUNK_SIZE
        return fetchBytes(audio.url, first, minOf(first + CHUNK_SIZE, audio.size) - 1)
    }

    private fun known() = start?.let { runCatching { it.await() }.getOrNull() } ?: synchronized(this) { whole }.await()

    private companion object {
        const val RETRIES = 4

        val threads: Executor = Executors.newCachedThreadPool { task ->
            Thread(task, "canción").apply { isDaemon = true }
        }

        /** Espera el resultado, y cualquier fallo sale como [IOException]. */
        fun <T> CompletableFuture<T>.await(): T = try {
            get()
        } catch (e: ExecutionException) {
            (e.cause as? IOException)?.let { throw it }
            throw IOException(e)
        } catch (e: CancellationException) {
            throw IOException(e)
        }
    }
}

/** [stream], tal como lo lee VLC. */
internal class SongMedia(private val stream: SongStream) : SeekableCallbackMedia() {
    private var position = 0L

    override fun onGetSize() = stream.size

    override fun onOpen(): Boolean {
        position = 0
        return true
    }

    override fun onRead(buffer: ByteArray, bufferSize: Int): Int {
        val count = stream.read(position, buffer, bufferSize)
        // Para VLC, 0 es el final y -1 un error.
        if (count < 0) return if (stream.failed) -1 else 0
        position += count
        return count
    }

    override fun onSeek(offset: Long): Boolean {
        position = offset
        return true
    }

    override fun onClose() = Unit
}

private val http: HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(10))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build()

private fun fetchRange(url: String, first: Long, last: Long): ByteArray {
    val response = http.send(
        HttpRequest.newBuilder(URI(url)).header("Range", "bytes=$first-$last").timeout(Duration.ofSeconds(20)).build(),
        HttpResponse.BodyHandlers.ofByteArray()
    )
    if (response.statusCode() == 403 || response.statusCode() == 410) throw ForbiddenException()
    val body = response.body()
    if (response.statusCode() != 206 || body.size.toLong() != last - first + 1)
        throw IOException("HTTP ${response.statusCode()}, ${body.size} bytes")
    return body
}
