package app.vigroove.android.utils

import app.vigroove.core.data.RADIO_KEY_PREFIX
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverArtTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun request(id: String = "HagwTbmyyVA", artwork: String?) =
        CoverRequest(id = id, artworkUri = artwork, artist = "Artist", title = "Title")

    @Test
    fun `every host YouTube Music serves covers from can be asked for a bigger one`() {
        listOf(
            "https://lh3.googleusercontent.com/abc=w60-h60-l90-rj",
            "https://yt3.googleusercontent.com/abc=w60-h60-l90-rj",
            "https://yt3.ggpht.com/abc=s192"
        ).forEach { url ->
            assertTrue("-w512-h512" in url.resized(512), url)
            assertFalse(isSearchable(request(artwork = url)), url)
        }
    }

    @Test
    fun `only songs whose own cover is small are searched for`() {
        assertTrue(isSearchable(request(artwork = FRAME)))
        assertTrue(isSearchable(request(artwork = null)))
        assertFalse(isSearchable(request(artwork = "content://media/external/audio/albumart/1")))
        assertFalse(isSearchable(request(id = "local:1", artwork = null)))
        assertFalse(isSearchable(request(id = "${RADIO_KEY_PREFIX}https://a.example/live", artwork = FRAME)))
    }

    @Test
    fun `the video of a frame is found, and nothing else`() {
        assertEquals("HagwTbmyyVA", videoIdOfFrame(FRAME))
        assertEquals("HagwTbmyyVA", videoIdOfFrame("https://i.ytimg.com/vi_webp/HagwTbmyyVA/hqdefault.webp"))
        assertNull(videoIdOfFrame("https://a.example/vi/HagwTbmyyVA/hqdefault.jpg"))
    }

    @Test
    fun `a Deezer cover is only made smaller`() {
        val url = "https://cdn-images.dzcdn.net/images/cover/abc/1000x1000-000000-80-0-0.jpg"

        assertEquals(url.replace("1000x1000", "150x150"), url.deezerCover(150))
        assertEquals(url, url.deezerCover(1400))
        assertEquals(FRAME, FRAME.deezerCover(150))
    }

    @Test
    fun `the first cover chosen is kept, also after a restart`() {
        val file = folder.newFile()
        val store = CoverStore()

        assertEquals("https://a" to true, store.put("song", "https://a"))
        store.append(file, "song", "https://a")
        assertEquals("https://a" to false, store.put("song", "https://b"))

        assertEquals("https://a", CoverStore().apply { load(file) }["song"])
    }

    @Test
    fun `a damaged file loses only the broken lines, and does not grow forever`() {
        val file = folder.newFile().apply { writeText("one\thttps://1\ntwo\thttps://2\nthree\thttps://3\nfour\thtt") }
        val store = CoverStore(limit = 2).apply { load(file) }

        assertNull(store["one"])
        assertEquals("https://3", store["three"])
        assertNull(store["four"])
        assertEquals("two\thttps://2\nthree\thttps://3\n", file.readText())
    }

    private companion object {
        const val FRAME = "https://i.ytimg.com/vi/HagwTbmyyVA/hqdefault.jpg?sqp=abc&rs=def"
    }
}
