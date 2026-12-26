package app.vigroove.providers.deezer.requests

import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CachedLookupTest {
    private val cache = mutableMapOf<String, String>()

    @Test
    fun `an answer is asked for only once, even an empty one`() {
        val asked = mutableListOf<String>()
        fun lookup(key: String, answer: String?) = cache.cachedLookup(key) {
            asked += key
            answer
        }

        repeat(2) { assertEquals("cover", lookup("a", "cover")) }
        repeat(2) { assertNull(lookup("b", null)) }
        assertEquals(listOf("a", "b"), asked)
    }

    @Test
    fun `a failure is not remembered`() {
        assertNull(cache.cachedLookup("a") { throw IOException("offline") })
        assertEquals("cover", cache.cachedLookup("a") { "cover" })
    }

    @Test
    fun `a cancellation is passed on and not remembered`() {
        assertFailsWith<CancellationException> { cache.cachedLookup("a") { throw CancellationException("skip") } }
        assertTrue(cache.isEmpty())
    }

    @Test
    fun `an error body counts as a failure`() {
        assertNull(
            cache.cachedLookup("a") {
                DeezerError(message = "Quota limit exceeded", code = 4).throwIfPresent()
                "unreachable"
            }
        )
        assertTrue(cache.isEmpty())
    }

    @Test
    fun `not being able to ask is not the same as finding nothing`() {
        assertTrue(cache.lookup("a") { throw IOException("offline") }.isFailure)
        assertEquals(Result.success(null), cache.lookup("a") { null })
        assertEquals(Result.success(null), cache.lookup("a") { "asked again" })
    }
}
