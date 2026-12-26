package app.vigroove.providers.github

import app.vigroove.providers.github.models.Release
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

private const val HELLO_SHA256 = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

class UpdaterTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** La respuesta real de la API de GitHub para este repositorio. */
    private val published = json
        .decodeFromString<List<Release>>(checkNotNull(javaClass.getResource("/releases.json")).readText())
        .single()
    private val stable = published.copy(preRelease = false)
    private val isAppImage: (String) -> Boolean = { it.endsWith(".AppImage") }

    private fun tempFile() = File.createTempFile("update", null).also { it.deleteOnExit() }

    @Test
    fun `picks the file of this platform`() {
        val update = listOf(stable).newestUpdate(isNewer = { true }, matches = isAppImage)

        assertEquals("1.0.0", update?.version)
        assertEquals("ViGroove-1.0.0-x86_64.AppImage", update?.asset?.name)
    }

    @Test
    fun `ignores betas, drafts, old versions and releases without a file for this platform`() {
        assertNull(listOf(published).newestUpdate({ true }, isAppImage))
        assertNull(listOf(stable.copy(draft = true)).newestUpdate({ true }, isAppImage))
        assertNull(listOf(stable).newestUpdate({ false }, isAppImage))
        assertNull(listOf(stable).newestUpdate({ true }, { it.endsWith(".apk") }))
    }

    @Test
    fun `keeps a download that matches its checksum`() {
        val target = tempFile()
        val progress = mutableListOf<Int>()

        saveVerified("hello".byteInputStream(), target, "sha256:$HELLO_SHA256", size = 5) { progress += it }

        assertEquals("hello", target.readText())
        assertEquals(100, progress.last())
    }

    @Test
    fun `deletes a download that doesn't match its checksum`() {
        val target = tempFile()

        assertFailsWith<IOException> {
            saveVerified("hellO".byteInputStream(), target, "sha256:$HELLO_SHA256", size = 5)
        }
        assertFalse(target.exists())
    }

    @Test
    fun `refuses to download without a published checksum`() {
        assertFailsWith<IOException> { saveVerified("hello".byteInputStream(), tempFile(), null, size = 5) }
    }
}
