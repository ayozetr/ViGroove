package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Carátula en alta resolución (`cover_xl`, 1000×1000) para artista+título, buscando en Deezer con `limit=1`.
 *
 * Devuelve `null` si no hay título, si Deezer no encuentra nada o si la petición falla — el llamador debe
 * **quedarse entonces con la miniatura que ya tenga** (p. ej. la de YouTube). Con `limit=1` puede devolver
 * otra edición del disco, así que es una mejora "best effort", no una fuente de verdad.
 */
suspend fun Deezer.highResCover(artist: String?, title: String?): String? {
    val cleanTitle = title?.trim().orEmpty()
    if (cleanTitle.isBlank()) return null
    val query = "${artist?.trim().orEmpty()} $cleanTitle".trim()

    return runCatchingCancellable {
        httpClient.get("/search") {
            parameter("limit", 1)
            parameter("q", query)
        }.body<SearchResponse>()
            .data.firstOrNull()
            ?.album?.coverXl
            ?.takeIf { it.isNotBlank() }
    }?.getOrNull()
}

@Serializable
private data class SearchResponse(val data: List<Track> = emptyList())

@Serializable
private data class Track(val album: Album? = null)

@Serializable
private data class Album(
    @SerialName("cover_xl")
    val coverXl: String? = null
)
