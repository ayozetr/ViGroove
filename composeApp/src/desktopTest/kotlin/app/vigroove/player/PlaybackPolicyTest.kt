package app.vigroove.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackPolicyTest {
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
