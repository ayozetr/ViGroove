package app.vigroove.player

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SongStreamTest {
    private val song = ByteArray(CHUNK_SIZE * 3 + 1000) { (it / 7).toByte() }
    private val size = song.size.toLong()
    private val start = FoundAudio("principio", "251", size)
    private val whole = FoundAudio("entera", "251", size)

    private fun bytes(first: Long, last: Long) = song.copyOfRange(first.toInt(), last.toInt() + 1)

    /** Como YouTube: por la dirección rápida solo da el primer trozo. */
    private fun youTube(url: String, first: Long, last: Long): ByteArray {
        if (url == "principio" && first > 0) throw ForbiddenException()
        return bytes(first, last)
    }

    private fun SongStream.readAll(from: Long = 0): ByteArray {
        val buffer = ByteArray(10_000)
        var read = byteArrayOf()
        var position = from
        while (true) {
            val count = read(position, buffer, buffer.size)
            if (count < 0) return read
            read += buffer.copyOf(count)
            position += count
        }
    }

    @Test
    fun `suena antes de tener la direccion entera y sigue con ella sin saltos`() {
        val found = CountDownLatch(1)
        val stream = SongStream({ start }, { found.await(); whole }, ::youTube)
        stream.open()
        assertEquals(1000, stream.read(0, ByteArray(1000), 1000))

        found.countDown()
        assertContentEquals(song, stream.readAll())
        assertFalse(stream.failed)
    }

    @Test
    fun `sin via rapida espera a la entera`() {
        val stream = SongStream({ throw IOException() }, { whole }, ::youTube)
        stream.open()
        assertContentEquals(song, stream.readAll())
    }

    @Test
    fun `se puede empezar por la mitad`() {
        val stream = SongStream({ start }, { whole }, ::youTube)
        stream.open()
        assertContentEquals(song.copyOfRange(700_000, song.size), stream.readAll(from = 700_000))
    }

    @Test
    fun `prepara el trozo por el que se va a seguir`() {
        val requested = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
        val stream = SongStream(null, { whole }, fetchBytes = { _, first, last ->
            requested += first / CHUNK_SIZE
            bytes(first, last)
        }, executor = Runnable::run)
        stream.open()
        stream.preload(0.5)
        assertEquals(setOf(0L, 1L), requested.toSet())
        assertTrue(stream.isUsable())
    }

    @Test
    fun `sin la direccion entera hace falta otro`() {
        val stream = SongStream({ start }, { throw IOException() }, ::youTube, executor = Runnable::run)
        stream.open()
        assertFalse(stream.isUsable())
    }

    @Test
    fun `sin ninguna direccion no se abre`() {
        val stream = SongStream({ throw IOException() }, { throw IOException() }, ::youTube, retryWaitMs = 1)
        assertFailsWith<IOException> { stream.open() }
    }

    @Test
    fun `no mezcla dos archivos distintos`() {
        val found = CountDownLatch(1)
        val stream = SongStream({ start }, { found.await(); whole.copy(format = "140") }, ::youTube, retryWaitMs = 1)
        stream.open()
        found.countDown()
        assertContentEquals(song.copyOf(CHUNK_SIZE), stream.readAll())
        assertTrue(stream.failed)
    }

    @Test
    fun `busca otra direccion cuando caduca`() {
        val searches = AtomicInteger()
        val stream = SongStream(
            findStart = null,
            findWhole = { whole.copy(url = "entera ${searches.incrementAndGet()}") },
            fetchBytes = { url, first, last ->
                if (url == "entera 1" && first > 0) throw ForbiddenException()
                bytes(first, last)
            }
        )
        stream.open()
        assertContentEquals(song, stream.readAll())
        assertEquals(2, searches.get())
    }

    @Test
    fun `aguanta un corte de red`() {
        val requests = AtomicInteger()
        val stream = SongStream(null, { whole }, retryWaitMs = 1, fetchBytes = { _, first, last ->
            if (requests.incrementAndGet() % 2 == 0) throw IOException("sin red")
            bytes(first, last)
        })
        stream.open()
        assertContentEquals(song, stream.readAll())
        assertFalse(stream.failed)
    }

    @Test
    fun `cerrar suelta a quien espera y no cuenta como fallo`() {
        val never = CountDownLatch(1)
        val stream = SongStream({ start }, { never.await(); whole }, ::youTube)
        stream.open()
        var count = 0
        val reader = thread { count = stream.read(CHUNK_SIZE + 5L, ByteArray(10), 10) }
        Thread.sleep(200)
        stream.close()
        reader.join(5000)
        assertFalse(reader.isAlive)
        assertEquals(-1, count)
        assertFalse(stream.failed)
        never.countDown()
    }
}
