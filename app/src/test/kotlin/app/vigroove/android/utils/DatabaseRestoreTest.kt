package app.vigroove.android.utils

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DatabaseRestoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun header(version: Int, magic: String = "SQLite format 3\u0000") = ByteBuffer.allocate(100)
        .put(magic.toByteArray())
        .putInt(60, version)
        .array()

    @Test
    fun `reads the version from the header`() {
        assertEquals(31, sqliteUserVersion(header(version = 31)))
        assertEquals(300, sqliteUserVersion(header(version = 300)))
    }

    @Test
    fun `rejects what is not a database`() {
        assertNull(sqliteUserVersion(header(version = 31, magic = "PK")))
        assertNull(sqliteUserVersion(header(version = 31).copyOf(50)))
        assertNull(sqliteUserVersion(ByteArray(0)))
    }

    @Test
    fun `the old write-ahead log does not survive the swap`() {
        val live = folder.newFile("data.db").apply { writeText("old") }
        val wal = File("${live.path}-wal").apply { writeText("old pages") }
        val restored = folder.newFile("data.db.restore").apply { writeText("new") }

        replaceDatabase(restored = restored, live = live)

        assertEquals("new", live.readText())
        assertFalse(wal.exists())
        assertFalse(restored.exists())
    }
}
