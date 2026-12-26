package app.vigroove.android.sync

import app.vigroove.android.models.Event
import app.vigroove.android.models.EventWithSong
import app.vigroove.android.models.Song
import kotlin.test.Test
import kotlin.test.assertEquals

class HistorySyncTest {
    private fun play(songId: String, timestamp: Long) = EventWithSong(
        event = Event(songId = songId, timestamp = timestamp, playTime = 30_000, device = "Pixel"),
        song = Song(id = songId, title = "Title $songId", durationText = "3:00", thumbnailUrl = null)
    )

    @Test
    fun `local songs are not exported`() {
        val snapshot = HistorySync.decode(
            HistorySync.encode(listOf(play("abc", 1), play("local:42", 2), play("abc", 3)))
        )

        assertEquals(listOf("abc"), snapshot.songs.map { it.id })
        assertEquals(listOf(1L, 3L), snapshot.events.map { it.timestamp })
        assertEquals("Pixel", snapshot.events.first().device)
    }

    @Test
    fun `local songs in an older snapshot are ignored`() {
        val snapshot = HistorySync.decode(
            """
            {
              "version": 1,
              "songs": [{"id": "local:42", "title": "Mine"}, {"id": "abc", "title": "Song"}],
              "events": [
                {"songId": "local:42", "timestamp": 1, "playTime": 5},
                {"songId": "abc", "timestamp": 2, "playTime": 5}
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf("abc"), snapshot.songs.map { it.id })
        assertEquals(listOf("abc"), snapshot.events.map { it.songId })
    }
}
