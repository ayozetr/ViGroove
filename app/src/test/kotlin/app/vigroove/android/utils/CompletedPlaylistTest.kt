package app.vigroove.android.utils

import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CompletedPlaylistTest {
    private fun song(id: String) = Innertube.SongItem(
        info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null,
        album = null,
        durationText = null,
        explicit = false,
        thumbnail = null
    )

    private fun songsPage(vararg ids: String, continuation: String? = null) =
        Innertube.ItemsPage(items = ids.map(::song), continuation = continuation)

    private fun complete(
        next: Result<Innertube.ItemsPage<Innertube.SongItem>?>?,
        maxDepth: Int = Int.MAX_VALUE
    ) = runBlocking {
        val first = Innertube.PlaylistOrAlbumPage(
            title = null,
            description = null,
            authors = null,
            year = null,
            thumbnail = null,
            url = null,
            songsPage = songsPage("a", continuation = "next"),
            otherVersions = null,
            otherInfo = null
        )

        assertNotNull(
            Result.success(first).completed(maxDepth = maxDepth, fetchPage = { next }).getOrThrow().songsPage
        )
    }

    @Test
    fun `joins every page`() {
        val page = complete(next = Result.success(songsPage("b")))

        assertEquals(listOf("a", "b"), page.items?.map { it.key })
        assertNull(page.continuation)
    }

    @Test
    fun `a failed page keeps the songs and marks the list as incomplete`() {
        listOf(Result.failure(IOException()), Result.success(null), null).forEach { next ->
            val page = complete(next = next)

            assertEquals(listOf("a"), page.items?.map { it.key })
            assertEquals("next", page.continuation)
        }
    }

    @Test
    fun `an empty last page or the depth limit is a normal end`() {
        assertNull(complete(next = Result.success(songsPage())).continuation)
        assertNull(complete(next = null, maxDepth = 0).continuation)
    }
}
