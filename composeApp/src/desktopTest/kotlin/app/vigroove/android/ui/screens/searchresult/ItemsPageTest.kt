package app.vigroove.android.ui.screens.searchresult

import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItemsPageTest {
    private fun page(vararg ids: String, continuation: String? = null) = Innertube.ItemsPage(
        items = ids.map { id ->
            Innertube.SongItem(
                info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
                authors = null,
                album = null,
                durationText = null,
                explicit = false,
                thumbnail = null
            )
        },
        continuation = continuation
    )

    private val Innertube.ItemsPage<Innertube.SongItem>.ids get() = items?.map { it.key }

    @Test
    fun `accumulates pages without repeating songs`() {
        val merged = page("a", "b", continuation = "1").append(page("b", "c", continuation = "2"))

        assertEquals(listOf("a", "b", "c"), merged.ids)
        assertEquals("2", merged.continuation)
    }

    @Test
    fun `the last page ends the list`() {
        assertNull(page("a", continuation = "1").append(page("b")).continuation)
        assertNull(page("a", continuation = "1").append(null).continuation)
    }

    @Test
    fun `a page that leads nowhere ends the list`() {
        assertNull(page("a", continuation = "1").append(page("b", continuation = "1")).continuation)
        assertNull(page("a", continuation = "1").append(page("a", continuation = "2")).continuation)
    }

    @Test
    fun `an empty first page still follows its continuation`() {
        val none: Innertube.ItemsPage<Innertube.SongItem>? = null

        assertEquals("1", none.append(page(continuation = "1")).continuation)
    }
}
