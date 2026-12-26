package app.vigroove.providers.lrclib

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LrcParserTest {
    private fun lyrics(raw: String) =
        LrcParser.parse(raw).orEmpty().filterIsInstance<LrcParser.Line.Lyric>().map { it.timestamp to it.line }

    @Test
    fun `reads timestamps with two and three decimals`() {
        assertEquals(
            listOf(61_500L to "one", 62_345L to "two", 6_000_000L to "three"),
            lyrics("[01:01.50] one\n[01:02.345]two\n[100:00.00]three")
        )
    }

    @Test
    fun `a hash inside the lyrics is part of the text`() {
        assertEquals(listOf(1_000L to "We're #1 tonight"), lyrics("# comment\n[00:01.00]We're #1 tonight"))
    }

    @Test
    fun `reads the metadata`() {
        val metadata = LrcParser.parse("[ar: Rosalía]\n[00:01.00]a").orEmpty()
            .filterIsInstance<LrcParser.Line.Metadata>().single()
        assertEquals("ar" to "Rosalía", metadata.key to metadata.value)
    }

    @Test
    fun `plain text is not an lrc file`() {
        assertNull(LrcParser.parse("just\nsome text"))
        assertNull(LrcParser.parse(""))
    }
}
