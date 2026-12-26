package app.vigroove.android.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class ChunkedDataSourceTest {
    private fun requests(total: Long) = generateSequence(0L to requestLengthAt(0L, total)) { (offset, length) ->
        length?.let { offset + it to requestLengthAt(offset + it, total) }
    }.mapNotNull { it.second }.toList()

    @Test
    fun `a song fits in one request`() = assertEquals(listOf(3_736_835L), requests(3_736_835L))

    @Test
    fun `a long mix is asked for in pieces that add up to all of it`() {
        val pieces = requests(398_884_282L)

        assertEquals(398_884_282L, pieces.sum())
        assertEquals(10L * 1024 * 1024, pieces.max())
        assertEquals(39, pieces.size)
    }

    @Test
    fun `nothing is asked for past the end`() {
        assertEquals(listOf(10L * 1024 * 1024), requests(10L * 1024 * 1024))
        assertEquals(emptyList<Long>(), requests(0L))
    }
}
