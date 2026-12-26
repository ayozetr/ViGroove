package app.vigroove.android.service

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class YtDlpTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun wheel(vararg names: String) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            names.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(it.toByteArray())
            }
        }
    }.toByteArray()

    @Test
    fun `the package and the exact companion it needs are read from PyPI`() {
        val release = parsePackage(
            """
            {
              "info": {
                "version": "2026.12.12",
                "requires_dist": ["brotli; extra == \"default\"", "yt-dlp-ejs==0.9.0; extra == \"default\""]
              },
              "urls": [
                {"packagetype": "sdist", "url": "https://files.pythonhosted.org/a.tar.gz", "digests": {"sha256": "aa"}},
                {"packagetype": "bdist_wheel", "url": "https://files.pythonhosted.org/a.whl", "digests": {"sha256": "bb"}}
              ]
            }
            """.trimIndent()
        )

        assertEquals(PythonPackage("2026.12.12", "https://files.pythonhosted.org/a.whl", "bb", "0.9.0"), release)
    }

    @Test
    fun `versions are compared as numbers`() {
        assertTrue(isNewerVersion("2026.12.12", than = "2026.9.30"))
        assertTrue(isNewerVersion("2026.12.12.1", than = "2026.12.12"))
        assertFalse(isNewerVersion("2026.1.5", than = "2026.01.05"))
        assertFalse(isNewerVersion("partial", than = "2026.12.12"))
    }

    @Test
    fun `a package is unpacked with its folders`() {
        val target = File(folder.root, "out")
        unpackWheel(wheel("yt_dlp/__init__.py", "yt_dlp/utils/a.py"), target)

        assertEquals("yt_dlp/utils/a.py", File(target, "yt_dlp/utils/a.py").readText())
    }

    @Test
    fun `a package cannot write outside its folder`() {
        assertFailsWith<IOException> { unpackWheel(wheel("../evil.py"), File(folder.root, "out")) }
        assertFalse(File(folder.root, "evil.py").exists())
    }
}
