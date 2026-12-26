package app.vigroove.android.models

import kotlin.test.Test
import kotlin.test.assertEquals

class SongPlaylistMapTest {
    private fun playlist(vararg positions: Int) = positions.mapIndexed { index, position ->
        SongPlaylistMap(songId = "song$index", playlistId = 1, position = position)
    }

    private fun List<SongPlaylistMap>.orderAfter(changes: List<SongPlaylistMap>) =
        map { map -> changes.find { it.songId == map.songId } ?: map }.sortedBy { it.position }

    @Test
    fun `moves by index even when positions have gaps`() {
        val songs = playlist(0, 4, 5, 9)
        val result = songs.orderAfter(songs.moved(from = 3, to = 1))

        assertEquals(listOf("song0", "song3", "song1", "song2"), result.map { it.songId })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.position })
    }

    @Test
    fun `moves to the end`() {
        val songs = playlist(0, 1, 2)
        val result = songs.orderAfter(songs.moved(from = 0, to = 2))

        assertEquals(listOf("song1", "song2", "song0"), result.map { it.songId })
    }

    @Test
    fun `only returns the rows that change`() {
        assertEquals(listOf("song2", "song1"), playlist(0, 1, 2, 3).moved(from = 1, to = 2).map { it.songId })
        assertEquals(emptyList(), playlist(0, 1).moved(from = 5, to = 0))
    }
}
