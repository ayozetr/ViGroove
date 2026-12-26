package app.vigroove.android.ui.screens.home

import kotlin.test.Test
import kotlin.test.assertEquals

class RelatedSeedsTest {
    private val fallback = relatedSeeds(emptyList()).last()

    @Test
    fun `tries the most played songs before the fallback`() {
        assertEquals(listOf("a", "b", fallback), relatedSeeds(listOf("a", "b", "c")))
    }

    @Test
    fun `a single song is retried before giving up on it`() {
        assertEquals(listOf("a", "a", fallback), relatedSeeds(listOf("a")))
    }

    @Test
    fun `an empty library only uses the fallback`() {
        assertEquals(setOf(fallback), relatedSeeds(emptyList()).toSet())
    }
}
