package app.vigroove.musicimport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MusicImportTest {
    @Test
    fun `recognises the links of every platform`() {
        val links = mapOf(
            "https://open.spotify.com/intl-es/track/4uLU6hMCjMI75M1A2tKUQC?si=x" to MusicSource.Spotify,
            "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M" to MusicSource.Spotify,
            "https://www.deezer.com/es/album/302127" to MusicSource.Deezer,
            "https://music.apple.com/es/album/un-verano-sin-ti/1622045624" to MusicSource.Apple,
            "https://tidal.com/browse/track/77646168" to MusicSource.Tidal,
            "https://music.amazon.co.uk/albums/B09X1234AB" to MusicSource.Amazon
        )
        for ((url, source) in links) assertEquals(source, MusicImport.detectSource(url), url)
    }

    @Test
    fun `accepts links pasted without a scheme`() {
        assertEquals(MusicSource.Deezer, MusicImport.detectSource("deezer.com/track/3135556"))
        assertEquals(MusicSource.Apple, MusicImport.detectSource("music.apple.com/us/playlist/x/pl.abc123"))
    }

    @Test
    fun `rejects links where the platform is not the host`() {
        val links = listOf(
            "http://169.254.169.254/open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
            "https://evil.example/?u=https://www.deezer.com/track/3135556",
            "https://music.apple.com.evil.example/us/album/x/1622045624",
            "https://notdeezer.com/track/3135556",
            "file:///etc/passwd",
            ""
        )
        for (url in links) assertNull(MusicImport.detectSource(url), url)
    }

    @Test
    fun `links are always fetched over https`() {
        val expected = "https://music.apple.com/us/album/x/1"
        assertEquals(expected, MusicImport.canonicalUrl("music.apple.com/us/album/x/1"))
        assertEquals(expected, MusicImport.canonicalUrl(" http://music.apple.com/us/album/x/1 "))
        assertEquals(expected, MusicImport.canonicalUrl(expected))
        assertEquals("spotify:track:abc", MusicImport.canonicalUrl("spotify:track:abc"))
    }
}
