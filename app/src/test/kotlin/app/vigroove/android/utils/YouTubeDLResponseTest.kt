package app.vigroove.android.utils

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class YouTubeDLResponseTest {
    private val start = YouTubeDLResponse(id = "abc", formatId = "251", url = "https://one", fileSize = 100)

    @Test
    fun `the same file may come from two addresses`() = assertTrue(start.isSameFile(start.copy(url = "https://two")))

    @Test
    fun `another song, quality or size is another file`() {
        assertFalse(start.isSameFile(start.copy(id = "xyz")))
        assertFalse(start.isSameFile(start.copy(formatId = "140")))
        assertFalse(start.isSameFile(start.copy(fileSize = 101)))
    }
}
