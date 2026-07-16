package app.vigroove.providers.innertube.requests

import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.ContinuationResponse
import app.vigroove.providers.innertube.models.MusicShelfRenderer
import app.vigroove.providers.innertube.models.SearchResponse
import app.vigroove.providers.innertube.models.bodies.ContinuationBody
import app.vigroove.providers.innertube.models.bodies.SearchBody
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody

suspend fun <T : Innertube.Item> Innertube.searchPage(
    body: SearchBody,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
) = runCatchingCancellable {
    val response = client.post(SEARCH) {
        setBody(body)
        @Suppress("all")
        mask(
            "contents.tabbedSearchResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents.musicShelfRenderer(continuations,contents.$MUSIC_RESPONSIVE_LIST_ITEM_RENDERER_MASK)"
        )
    }.body<SearchResponse>()

    response
        .contents
        ?.tabbedSearchResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        // La ÚLTIMA sección que traiga estantería, no la última sección a secas.
        //
        // Antes era `lastOrNull()?.musicShelfRenderer`, y eso devuelve **null** en cuanto YouTube pone
        // cualquier otra cosa detrás de las canciones. Y pasa: la respuesta llega recortada por el
        // `X-Goog-FieldMask`, así que las secciones que no encajan **siguen viniendo, como `{}` vacío** —
        // si una cae la última, la cadena de `?.` se rompe entera.
        //
        // El fallo era invisible: `searchPage` devolvía `Result.success(null)`, o sea ÉXITO sin resultados.
        // Quien llama no puede distinguirlo de "no hay nada", y al importar una playlist salía
        // "No candidates were found" en temas que YouTube tiene de sobra — y en unos distintos cada vez,
        // según lo que Google decidiera añadir a esa respuesta.
        //
        // Se conserva `last`: la intención original es quedarse con la estantería de canciones, que va
        // DESPUÉS de la tarjeta de "Top result". Solo cambia que ahora se salta lo que no es estantería.
        ?.lastOrNull { it.musicShelfRenderer != null }
        ?.musicShelfRenderer
        ?.toItemsPage(fromMusicShelfRendererContent)
}

suspend fun <T : Innertube.Item> Innertube.searchPage(
    body: ContinuationBody,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
) = runCatchingCancellable {
    val response = client.post(SEARCH) {
        setBody(body)
        @Suppress("all")
        mask(
            "continuationContents.musicShelfContinuation(continuations,contents.$MUSIC_RESPONSIVE_LIST_ITEM_RENDERER_MASK)"
        )
    }.body<ContinuationResponse>()

    response
        .continuationContents
        ?.musicShelfContinuation
        ?.toItemsPage(fromMusicShelfRendererContent)
}

private fun <T : Innertube.Item> MusicShelfRenderer?.toItemsPage(
    mapper: (MusicShelfRenderer.Content) -> T?
) = Innertube.ItemsPage(
    items = this
        ?.contents
        ?.mapNotNull(mapper),
    continuation = this
        ?.continuations
        ?.firstOrNull()
        ?.nextContinuationData
        ?.continuation
)
