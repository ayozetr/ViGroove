package app.vigroove.android.utils

import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsSourcesTest {
    private val failure = Result.failure<String?>(IOException())

    @Test
    fun `a later source makes up for one that failed`() = runBlocking {
        assertEquals("la la", firstLyrics({ failure }, { Result.success("la la") }))
    }

    @Test
    fun `no lyrics is only an answer when every source replied`() = runBlocking {
        assertEquals("", firstLyrics({ Result.success(null) }, { Result.success(" ") }))
        assertNull(firstLyrics({ Result.success(null) }, { failure }))
        assertNull(firstLyrics({ null }, { Result.success(null) }))
    }
}
