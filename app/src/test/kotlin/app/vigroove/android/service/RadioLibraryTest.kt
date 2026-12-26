package app.vigroove.android.service

import app.vigroove.core.data.RadioStation
import kotlin.test.Test
import kotlin.test.assertEquals

class RadioLibraryTest {
    private fun station(id: String, url: String, favorite: Boolean = false) =
        RadioStation(id = id, name = id, streamUrl = url, favorite = favorite)

    @Test
    fun `a station added before the saved list is read is kept`() {
        val merged = mergeStations(
            saved = listOf(station("saved", "https://a.example/live")),
            added = listOf(station("new", "https://b.example/live"))
        )

        assertEquals(listOf("saved", "new"), merged.map { it.id })
    }

    @Test
    fun `an address that was already saved is not duplicated`() {
        val merged = mergeStations(
            saved = listOf(station("saved", "https://a.example/live")),
            added = listOf(station("new", "HTTPS://a.example/live/"))
        )

        assertEquals(listOf("saved"), merged.map { it.id })
    }

    @Test
    fun `favorites go first`() {
        val merged = mergeStations(
            saved = listOf(station("saved", "https://a.example/live")),
            added = listOf(station("new", "https://b.example/live", favorite = true))
        )

        assertEquals(listOf("new", "saved"), merged.map { it.id })
    }
}
