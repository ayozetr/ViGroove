package app.vigroove.android.service

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val removed = mutableListOf<String>()

    /** Solo sabe borrar, que es lo único que le pide el evictor. */
    private fun cacheOf(evictor: () -> KeepDownloadsEvictor): Cache {
        lateinit var cache: Cache
        cache = Proxy.newProxyInstance(javaClass.classLoader, arrayOf<Class<*>>(Cache::class.java)) { _, method, args ->
            check(method.name == "removeSpan") { method.name }
            val span = args[0] as CacheSpan
            removed += span.key
            evictor().onSpanRemoved(cache, span)
            null
        } as Cache
        return cache
    }

    private fun span(key: String, touched: Long, length: Long = 40) =
        CacheSpan(key, 0, length, touched, File(key))

    private fun evictor(kept: () -> Set<String>) =
        KeepDownloadsEvictor(maxBytes = 100) { kept().let { ids -> { id: String -> id in ids } } }

    @Test
    fun `the oldest song goes first, but never a download`() {
        lateinit var evictor: KeepDownloadsEvictor
        val cache = cacheOf { evictor }
        evictor = evictor { setOf("download") }.apply { onCacheInitialized() }

        evictor.onSpanAdded(cache, span("download", touched = 1))
        evictor.onSpanAdded(cache, span("old", touched = 2))
        evictor.onSpanAdded(cache, span("new", touched = 3))
        assertEquals(emptyList(), removed)

        evictor.onSpanAdded(cache, span("newest", touched = 4))
        assertEquals(listOf("old"), removed)
    }

    @Test
    fun `a download does not push out what was cached`() {
        lateinit var evictor: KeepDownloadsEvictor
        val cache = cacheOf { evictor }
        evictor = evictor { setOf("download") }.apply { onCacheInitialized() }

        evictor.onSpanAdded(cache, span("song", touched = 1))
        evictor.onStartFile(cache, "download", 0, 1_000)
        evictor.onSpanAdded(cache, span("download", touched = 2, length = 1_000))
        assertEquals(emptyList(), removed)
    }

    @Test
    fun `nothing is deleted when the downloads cannot be read`() {
        lateinit var evictor: KeepDownloadsEvictor
        val cache = cacheOf { evictor }
        evictor = evictor { error("locked") }.apply { onCacheInitialized() }

        evictor.onSpanAdded(cache, span("a", touched = 1, length = 1_000))
        assertEquals(emptyList(), removed)
    }

    @Test
    fun `the songs already saved move to the new folder`() {
        val old = folder.newFolder("cache", "exoplayer").apply { resolve("song").writeText("audio") }
        val new = File(folder.newFolder("files"), "exoplayer")

        assertEquals(new, relocate(from = old, to = new))
        assertEquals("audio", new.resolve("song").readText())
        assertFalse(old.exists())

        assertEquals(new, relocate(from = old, to = new))
    }

    @Test
    fun `a folder that cannot be moved keeps being used`() {
        val old = folder.newFolder("exoplayer")
        val unreachable = File(folder.root, "missing/exoplayer")

        assertEquals(old, relocate(from = old, to = unreachable))
        assertTrue(old.exists())
    }
}
