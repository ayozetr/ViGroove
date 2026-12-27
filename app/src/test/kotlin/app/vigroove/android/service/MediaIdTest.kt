package app.vigroove.android.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaIdTest {
    private fun parts(id: String) = MediaId(id).let { it.list?.id to it.item }

    @Test
    fun `a song knows which list it belongs to`() {
        assertEquals("playlists/3" to "abc", parts("playlists/3/abc"))
        assertEquals("albums/MPREb_1" to "abc", parts("albums/MPREb_1/abc"))
        assertEquals("artists/UC1" to MediaId.SHUFFLE_ALL, parts("artists/UC1/${MediaId.SHUFFLE_ALL}"))
        assertEquals("favorites" to "local:1", parts("favorites/local:1"))
    }

    @Test
    fun `a whole list has no song`() {
        assertEquals("playlists/3" to null, parts("playlists/3"))
        assertEquals("favorites" to null, parts("favorites"))
    }

    @Test
    fun `only search results have a video to look up`() {
        assertEquals("abc", (MediaId.SEARCH / "abc").searchResult)
        assertNull(MediaId("songs/abc").searchResult)
        assertNull(MediaId.SEARCH.searchResult)
    }

    @Test
    fun `folders and lone songs are not lists`() {
        listOf("root", "songs", "songs/abc", "playlists", "albums", "artists", "radio/uuid", "search/abc", "shuffle", "").forEach {
            assertNull(MediaId(it).list, it)
        }
    }
}
