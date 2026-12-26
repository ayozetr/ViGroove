package app.vigroove.player

import kotlin.test.Test
import kotlin.test.assertEquals

class EditedLyricsTest {
    private fun edit(text: String, isSynced: Boolean, wasSynced: Boolean) =
        editedLyrics(text, isSynced, wasSynced, synced = SYNCED, plain = PLAIN)

    @Test
    fun `editing one version keeps the other`() {
        assertEquals("[00:02.00]b" to PLAIN, edit("[00:02.00]b", isSynced = true, wasSynced = true))
        assertEquals(SYNCED to "b", edit("b", isSynced = false, wasSynced = false))
    }

    @Test
    fun `text of another kind replaces both versions`() {
        assertEquals(null to "b", edit("b", isSynced = false, wasSynced = true))
        assertEquals("[00:02.00]b" to null, edit("[00:02.00]b", isSynced = true, wasSynced = false))
    }

    @Test
    fun `clearing the only version leaves nothing`() {
        assertEquals(
            null to null,
            editedLyrics(" ", isSynced = false, wasSynced = false, synced = null, plain = PLAIN)
        )
    }

    private companion object {
        const val SYNCED = "[00:01.00]a"
        const val PLAIN = "a"
    }
}
