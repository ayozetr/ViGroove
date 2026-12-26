package app.vigroove.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackPolicyTest {
    @Test
    fun `el fundido empieza en silencio y acaba en silencio`() {
        assertEquals(0f, fadeFactor(positionMs = 0, durationMs = 100_000, windowMs = 4_000))
        assertEquals(0.5f, fadeFactor(positionMs = 2_000, durationMs = 100_000, windowMs = 4_000))
        assertEquals(1f, fadeFactor(positionMs = 50_000, durationMs = 100_000, windowMs = 4_000))
        assertEquals(0.25f, fadeFactor(positionMs = 99_000, durationMs = 100_000, windowMs = 4_000))
        assertEquals(0f, fadeFactor(positionMs = 100_500, durationMs = 100_000, windowMs = 4_000))
    }

    @Test
    fun `sin duracion conocida no se atenua la salida`() {
        assertEquals(1f, fadeFactor(positionMs = 10_000, durationMs = 0, windowMs = 4_000))
        assertEquals(1f, fadeFactor(positionMs = 10_000, durationMs = -1, windowMs = 4_000))
    }

    @Test
    fun `una emisora que corta sin parar acaba dandose por caida`() {
        var attempt = 0
        var waited = 0L
        while (true) {
            attempt = nextRadioAttempt(attempt, playedMs = 0)
            val wait = radioReconnectDelayMs(attempt) ?: break
            assertTrue(wait > 0)
            waited += wait
            assertTrue(attempt < 50, "no deja de reconectar")
        }
        assertTrue(waited >= 30_000, "se rinde antes de que un servidor pueda reiniciarse")
    }

    @Test
    fun `un corte tras sonar un buen rato empieza la cuenta de cero`() {
        assertEquals(1, nextRadioAttempt(previousAttempts = 5, playedMs = 10 * 60_000))
        assertNotNull(radioReconnectDelayMs(1))
        assertNull(radioReconnectDelayMs(6))
    }

    @Test
    fun `solo cuentan como bucle los finales instantaneos seguidos`() {
        var ends = 0
        repeat(2) { ends = nextInstantEnds(ends, playedMs = 10) }
        assertFalse(isEndlessLoop(ends, queueSize = 1))
        assertTrue(isEndlessLoop(nextInstantEnds(ends, playedMs = 10), queueSize = 1))
        assertEquals(0, nextInstantEnds(ends, playedMs = 180_000))
    }

    @Test
    fun `con la cola en bucle se da una vuelta entera antes de cortar`() {
        assertFalse(isEndlessLoop(instantEnds = 5, queueSize = 10))
        assertTrue(isEndlessLoop(instantEnds = 10, queueSize = 10))
    }
}
