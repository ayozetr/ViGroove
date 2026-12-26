package app.vigroove.providers.radiobrowser

import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RadioMetadataTest {
    @Test
    fun `takes the first stream of a pls`() {
        val pls = """
            [playlist]
            NumberOfEntries=2
            Title1=http is not an address
            file1 = https://radio.example/live?token=a=b
            File2=http://backup.example/live
        """.trimIndent()
        assertEquals("https://radio.example/live?token=a=b", RadioMetadata.firstStreamIn(pls))
    }

    @Test
    fun `an m3u address may contain an equals sign`() {
        val m3u = "\uFEFF#EXTM3U\r\n#EXTINF:-1,Radio\r\nHTTP://radio.example/live?id=5&k=v\r\n"
        assertEquals("HTTP://radio.example/live?id=5&k=v", RadioMetadata.firstStreamIn(m3u))
    }

    @Test
    fun `a file without addresses gives nothing`() {
        assertNull(RadioMetadata.firstStreamIn("<html><a href=\"http://radio.example\">x</a></html>"))
        assertNull(RadioMetadata.firstStreamIn("#EXTM3U\nlocal.mp3\n"))
    }

    @Test
    fun `reads no more than the limit even in small pieces`() {
        val data = ByteArray(100) { it.toByte() }
        val dripping = object : InputStream() {
            private val source = ByteArrayInputStream(data)
            override fun read() = source.read()
            override fun read(b: ByteArray, off: Int, len: Int) = source.read(b, off, minOf(len, 7))
        }
        assertContentEquals(data.copyOf(50), RadioMetadata.readAtMost(dripping, 50))
        assertContentEquals(data, RadioMetadata.readAtMost(ByteArrayInputStream(data), 500))
    }

    @Test
    fun `decodes titles in utf-8 and in latin-1`() {
        val title = "StreamTitle='Rosalía - Despechá';"
        assertEquals(title, RadioMetadata.decodeIcy(title.toByteArray(Charsets.UTF_8)))
        assertEquals(title, RadioMetadata.decodeIcy(title.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun `finds the title in a padded block`() {
        assertEquals(
            "Guns N' Roses - Don't Cry",
            RadioMetadata.parseStreamTitle("StreamTitle='Guns N' Roses - Don't Cry';StreamUrl='';\u0000\u0000")
        )
        assertEquals("A - B", RadioMetadata.parseStreamTitle("StreamTitle='A - B'\u0000\u0000\u0000"))
        assertNull(RadioMetadata.parseStreamTitle("StreamTitle='';\u0000"))
    }
}
