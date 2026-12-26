package app.vigroove.musicimport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackMatcherTest {
    private fun track(title: String, artists: String, durationMs: Long? = null) =
        ImportedTrack(title = title, artists = artists, durationMs = durationMs)

    private fun candidate(title: String, artists: String, id: String = title, durationSecs: Long? = null) =
        TrackMatcher.Candidate(id = id, title = title, artists = artists, album = null, durationSecs = durationSecs)

    @Test
    fun `a live version loses to the studio one`() {
        val best = TrackMatcher.bestMatch(
            track("Alive", "Pearl Jam"),
            listOf(candidate("Alive (Live)", "Pearl Jam"), candidate("Alive", "Pearl Jam"))
        )
        assertEquals("Alive", best?.candidate?.id)
    }

    @Test
    fun `forbidden words only count as whole words`() {
        assertEquals(100.0, TrackMatcher.nameMatch("Olive", "Olive"))
        assertEquals(100.0, TrackMatcher.nameMatch("Song", "Song Olive Discover"))
        assertEquals(85.0, TrackMatcher.nameMatch("Song", "Song Live"))
    }

    @Test
    fun `an artist name inside another one is not a match`() {
        assertTrue(TrackMatcher.artistMatch("Adele", "Madeleine Peyroux", "Hello") < 60.0)
        assertEquals(100.0, TrackMatcher.artistMatch("Adele", "AdeleVEVO", "Hello"))
    }

    @Test
    fun `titles in other alphabets are matched`() {
        assertNotNull(TrackMatcher.score(track("Группа крови", "Кино"), candidate("Группа Крови", "КИНО")))
        assertNotNull(TrackMatcher.score(track("夜に駆ける", "YOASOBI"), candidate("夜に駆ける", "YOASOBI")))
        assertNull(TrackMatcher.score(track("夜に駆ける", "YOASOBI"), candidate("アイドル", "YOASOBI")))
    }

    @Test
    fun `a very different duration rules out a doubtful match`() {
        assertNull(
            TrackMatcher.score(
                track("Hello", "Adele", durationMs = 295_000),
                candidate("Hello", "Adele", durationSecs = 3_600)
            )
        )
    }
}
