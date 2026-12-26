package app.vigroove.player

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublishDownloadTest {
    private val target = Files.createTempDirectory("downloads").toFile()
    private val staging = File(target, ".tmp").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        target.deleteRecursively()
    }

    @Test
    fun `mueve solo el fichero del tema pedido`() {
        File(staging, "abc.webm").writeText("audio")
        File(staging, "abcd.webm").writeText("otro")

        assertTrue(publishDownload(staging, target, "abc"))

        assertEquals("audio", File(target, "abc.webm").readText())
        assertFalse(File(staging, "abc.webm").exists())
        assertFalse(File(target, "abcd.webm").exists())
    }

    @Test
    fun `sin fichero o con uno vacio no hay descarga`() {
        assertFalse(publishDownload(staging, target, "abc"))
        File(staging, "abc.webm").createNewFile()
        assertFalse(publishDownload(staging, target, "abc"))
        assertFalse(File(target, "abc.webm").exists())
    }
}
