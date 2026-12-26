package app.vigroove.android.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackRulesTest {
    @Test
    fun `recovery gives up after a bounded number of attempts`() {
        val delays = generateSequence(0) { it + 1 }.map(::recoveryDelayMillis).takeWhile { it != null }.toList()

        assertTrue(delays.isNotEmpty())
        assertEquals(delays.sortedBy { it }, delays)
        assertNull(recoveryDelayMillis(delays.size))
    }

    @Test
    fun `connection errors are found however deep they are`() {
        assertTrue(RuntimeException(IOException(UnknownHostException())).isConnectionError())
        assertTrue(IOException(SocketTimeoutException()).isConnectionError())
        assertTrue(RuntimeException(UnreachableSourceException()).isConnectionError())
        assertFalse(RuntimeException(IOException("corrupt file")).isConnectionError())
    }

    @Test
    fun `stored ids become addresses the player understands`() {
        assertEquals("content://media/external/audio/media/42", playableUri("local:42"))
        assertEquals("https://example.com/live.m3u8", playableUri("radio:https://example.com/live.m3u8"))
        assertEquals("dQw4w9WgXcQ", playableUri("dQw4w9WgXcQ"))
    }

    @Test
    fun `next allowed index wraps around once and never lands on the current item`() {
        assertEquals(3, nextAllowedIndex(count = 4, current = 1) { it == 3 })
        assertEquals(0, nextAllowedIndex(count = 4, current = 2) { it == 0 })
        assertNull(nextAllowedIndex(count = 4, current = 1) { it == 1 })
        assertNull(nextAllowedIndex(count = 1, current = 0) { true })
        assertNull(nextAllowedIndex(count = 0, current = 0) { true })
    }

    @Test
    fun `tail is only reported near the end of a file of known length`() {
        assertEquals(100L, tailLength(position = 900, chunkLength = 512, contentLength = 1000))
        assertNull(tailLength(position = 0, chunkLength = 512, contentLength = 1000))
        assertNull(tailLength(position = 1000, chunkLength = 512, contentLength = 1000))
        assertNull(tailLength(position = 900, chunkLength = 512, contentLength = null))
    }

    @Test
    fun `sponsorblock skips inside a segment and waits outside`() {
        val segments = listOf(10_000L..20_000L, 60_000L..70_000L)

        assertEquals(SponsorBlockStep.SkipTo(20_000), sponsorBlockStep(segments, 10_000, 1f))
        assertEquals(SponsorBlockStep.SkipTo(70_000), sponsorBlockStep(segments, 65_000, 1f))
        assertEquals(SponsorBlockStep.Wait(500), sponsorBlockStep(segments, 9_500, 1f))
        assertEquals(SponsorBlockStep.Wait(250), sponsorBlockStep(segments, 9_500, 2f))
    }

    @Test
    fun `sponsorblock never spins`() {
        val segments = listOf(10_000L..20_000L)

        listOf(0L, 9_999L, 20_000L, 500_000L).forEach { position ->
            val step = sponsorBlockStep(segments, position, 1f)
            // En el borde del tramo no se salta otra vez: sería un bucle de saltos al mismo sitio.
            assertTrue(step is SponsorBlockStep.Wait && step.millis > 0, "at $position: $step")
        }
    }

    @Test
    fun `a failed load is retried only after the interval`() {
        val gate = RetryGate(intervalMillis = 1_000)
        assertFalse(gate.shouldRetry(now = 5_000))

        gate.onFailure(now = 5_000)
        assertFalse(gate.shouldRetry(now = 5_999))
        assertTrue(gate.shouldRetry(now = 6_000))

        gate.reset()
        assertFalse(gate.shouldRetry(now = 9_000))
    }

    @Test
    fun `media ids split into folder and child`() {
        val id = MediaId.SONGS / "abc/def"

        assertEquals(MediaId.SONGS, id.folder)
        assertEquals("abc/def", id.child)
        assertNull(MediaId.SHUFFLE.child)
    }

    @Test
    fun `a song that left the list still plays, and an unknown one does not play another`() {
        val songs = listOf(song("a"), song("b"))

        assertEquals(songs to 1, queueStartingAt(songs, "b", stored = null))

        val (queue, index) = assertNotNull(queueStartingAt(songs, "c", stored = song("c")))
        assertEquals("c", queue[index].id)
        assertEquals(3, queue.size)

        assertNull(queueStartingAt(songs, "c", stored = null))
    }

    @Test
    fun `a slow first request does not hold back the second one`() = runBlocking {
        val secondStarted = CompletableDeferred<Unit>()

        // La primera no acaba hasta que arranca la segunda: una detrás de otra se quedarían esperando.
        val result = withTimeout(10_000L) {
            overlapping(
                headStart = 1L,
                first = { secondStarted.await().let { "first" } },
                second = { secondStarted.complete(Unit).let { "second" } }
            )
        }

        assertEquals("first" to "second", result)
    }

    @Test
    fun `skipping during the head start never launches the second request`() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        var launched = false

        val job = launch {
            overlapping(
                headStart = 60_000L,
                first = {
                    firstStarted.complete(Unit)
                    awaitCancellation()
                },
                second = { launched = true }
            )
        }
        firstStarted.await()
        job.cancelAndJoin()

        assertFalse(launched)
    }
}
