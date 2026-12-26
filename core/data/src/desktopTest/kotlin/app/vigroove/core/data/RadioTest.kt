package app.vigroove.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RadioTest {
    private val full = RadioStation(
        id = "1",
        name = "Radio 3",
        streamUrl = "https://radio.example/live?a=b",
        imageUrl = "https://radio.example/logo.png",
        tags = "indie",
        country = "ES",
        addedAt = 1_700_000_000_000,
        directoryId = "uuid-1",
        favorite = true
    )

    private fun read(line: String) = radioStationFromTsv(line) { "host of $it" }

    @Test
    fun `a station survives being written and read`() {
        assertEquals(full, read(full.toTsvLine()))
        val minimal = RadioStation(id = "2", name = "x", streamUrl = "http://x.example")
        assertEquals(minimal, read(minimal.toTsvLine()))
    }

    @Test
    fun `separators inside a field do not break the line`() {
        val line = full.copy(name = "Radio\t3\nFM").toTsvLine()
        assertEquals("Radio 3 FM", read(line)?.name)
        assertEquals(full.streamUrl, read(line)?.streamUrl)
    }

    @Test
    fun `reads files from before the last columns existed`() {
        val old = read("1\tRadio 3\thttp://x.example\t\t\t\t5")
        assertEquals(RadioStation(id = "1", name = "Radio 3", streamUrl = "http://x.example", addedAt = 5), old)
    }

    @Test
    fun `skips lines without an id or an address and names the nameless`() {
        assertNull(read(""))
        assertNull(read("\tRadio\thttp://x.example"))
        assertNull(read("1\tRadio"))
        assertEquals("host of http://x.example", read("1\t\thttp://x.example")?.name)
    }

    @Test
    fun `reads a pasted list`() {
        var next = 0
        val stations = parseStationLines(
            text = """
                # my stations
                http://a.example/live
                https://b.example/live | Radio B | rock | ES | ignored

                not an address | Radio C
            """.trimIndent(),
            idFactory = { "${next++}" },
            hostOf = { it.substringAfter("://").substringBefore('/') }
        )
        assertEquals(
            listOf(
                RadioStation(id = "0", name = "a.example", streamUrl = "http://a.example/live"),
                RadioStation("1", "Radio B", "https://b.example/live", tags = "rock", country = "ES")
            ),
            stations
        )
    }

    @Test
    fun `favourites go first and the rest keeps its order`() {
        val stations = listOf("a" to false, "b" to true, "c" to false, "d" to true)
            .map { (id, favorite) -> full.copy(id = id, favorite = favorite) }
        assertEquals(listOf("b", "d", "a", "c"), stations.sortedForDisplay().map { it.id })
    }
}
