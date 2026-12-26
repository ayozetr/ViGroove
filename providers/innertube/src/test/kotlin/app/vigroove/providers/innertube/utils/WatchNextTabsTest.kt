package app.vigroove.providers.innertube.utils

import app.vigroove.providers.innertube.models.NextResponse
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchNextTabsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /** Respuesta de `/next` con una pestaña por cada `browseId`; `null` = pestaña sin él. */
    private fun response(vararg browseIds: String?): NextResponse {
        val tabs = browseIds.joinToString(",") { id ->
            val endpoint = id?.let { """"endpoint":{"browseEndpoint":{"browseId":"$it"}},""" }.orEmpty()
            """{"tabRenderer":{$endpoint"title":"x"}}"""
        }
        return json.decodeFromString<NextResponse>(
            """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":
                {"watchNextTabbedResultsRenderer":{"tabs":[$tabs]}}}}}"""
        )
    }

    @Test
    fun `finds each tab wherever it is`() {
        val withComments = response(null, "MPLYabc", null, "MPTRabc")
        assertEquals("MPTRabc", withComments.watchNextBrowseId(BROWSE_ID_RELATED, fallbackIndex = 2))
        assertEquals("MPLYabc", withComments.watchNextBrowseId(BROWSE_ID_LYRICS, fallbackIndex = 1))
    }

    @Test
    fun `falls back to the position if the prefixes change`() {
        assertEquals("NEWabc", response(null, null, "NEWabc").watchNextBrowseId(BROWSE_ID_RELATED, fallbackIndex = 2))
    }

    @Test
    fun `gives nothing when the tab is missing`() {
        assertNull(response(null, "MPLYabc").watchNextBrowseId(BROWSE_ID_RELATED, fallbackIndex = 2))
        assertNull(NextResponse(contents = null).watchNextBrowseId(BROWSE_ID_RELATED, fallbackIndex = 2))
    }
}
