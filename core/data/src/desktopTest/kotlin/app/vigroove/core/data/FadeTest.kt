package app.vigroove.core.data

import app.vigroove.core.data.utils.fadeFactor
import kotlin.test.Test
import kotlin.test.assertEquals

class FadeTest {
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
}
