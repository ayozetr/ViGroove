package app.vigroove.providers.innertube.requests

import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.BrowseResponse
import app.vigroove.providers.innertube.models.NextResponse
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.models.bodies.NextBody
import app.vigroove.providers.innertube.utils.BROWSE_ID_LYRICS
import app.vigroove.providers.innertube.utils.watchNextBrowseId
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody

suspend fun Innertube.lyrics(body: NextBody) = runCatchingCancellable {
    val nextResponse = client.post(NEXT) {
        setBody(body)
        @Suppress("all")
        mask(
            "contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer.watchNextTabbedResultsRenderer.tabs.tabRenderer(endpoint,title)"
        )
    }.body<NextResponse>()

    // Por prefijo y no por posición: hoy Lyrics cae en el índice 1, pero es la misma lista de pestañas que
    // ya movió Related de sitio y dejó las "Selecciones rápidas" sin cargar. Ver `watchNextBrowseId`.
    val browseId = nextResponse
        .watchNextBrowseId(prefix = BROWSE_ID_LYRICS, fallbackIndex = 1)
        ?: return@runCatchingCancellable null

    val response = client.post(BROWSE) {
        setBody(BrowseBody(browseId = browseId))
        mask("contents.sectionListRenderer.contents.musicDescriptionShelfRenderer.description")
    }.body<BrowseResponse>()

    response.contents
        ?.sectionListRenderer
        ?.contents
        ?.firstOrNull()
        ?.musicDescriptionShelfRenderer
        ?.description
        ?.text
}
