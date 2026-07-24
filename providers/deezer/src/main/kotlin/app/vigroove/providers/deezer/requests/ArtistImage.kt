package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Caché por nombre de artista: evita re-descargas al recomponerse el Grooveback. "" = buscado y sin resultado.
private val artistImageCache = ConcurrentHashMap<String, String>()

/**
 * Foto del artista en alta resolución (`picture_xl`, 1000×1000) buscando por nombre en Deezer con `limit=1`.
 *
 * YouTube no siempre trae imagen de artista (los importados y muchos reproducidos quedan sin ella), así que
 * el Grooveback mostraba un círculo vacío. Devuelve `null` si no hay nombre, si Deezer no encuentra nada o si
 * la petición falla — el llamador se queda entonces con lo que tenga (normalmente nada).
 */
suspend fun Deezer.artistImage(name: String?): String? {
    val query = name?.trim().orEmpty()
    if (query.isBlank()) return null
    artistImageCache[query]?.let { return it.ifEmpty { null } }

    val image = runCatchingCancellable {
        httpClient.get("/search/artist") {
            parameter("limit", 1)
            parameter("q", query)
        }.body<ArtistSearchResponse>()
            .data.firstOrNull()
            ?.pictureXl
            ?.takeIf { it.isNotBlank() }
    }?.getOrNull()

    artistImageCache[query] = image.orEmpty()
    return image
}

@Serializable
private data class ArtistSearchResponse(val data: List<Artist> = emptyList())

@Serializable
private data class Artist(
    @SerialName("picture_xl")
    val pictureXl: String? = null
)
