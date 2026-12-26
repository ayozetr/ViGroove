package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable

// "artista|título" → género (o "" si no se encontró). Cacheado en memoria: el Grooveback resuelve los mismos
// temas top varias veces y esto son 2 peticiones por tema.
private val genreCache = lruCache<String, String>(512)

/**
 * Género de un tema, **inferido** vía Deezer, ya que YouTube no lo da: busca el tema, coge su álbum y
 * devuelve el primer género del álbum. Es una aproximación (el álbum puede tener un género genérico o
 * ninguno). Devuelve `null` si no hay título, si no encuentra nada o si falla la red.
 */
suspend fun Deezer.genreOf(artist: String?, title: String?): String? {
    val cleanTitle = title?.trim().orEmpty()
    if (cleanTitle.isBlank()) return null
    val key = "${artist?.trim().orEmpty()}|$cleanTitle"
    return genreCache.cachedLookup(key) {
        val albumId = httpClient.get("/search") {
            parameter("limit", 1)
            parameter("q", "${artist?.trim().orEmpty()} $cleanTitle".trim())
        }.body<GenreSearch>()
            .also { it.error.throwIfPresent() }
            .data.firstOrNull()?.album?.id ?: return@cachedLookup null

        httpClient.get("/album/$albumId").body<GenreAlbum>()
            .also { it.error.throwIfPresent() }
            .genres?.data?.firstOrNull()?.name
            ?.takeIf { it.isNotBlank() }
    }
}

@Serializable
private data class GenreSearch(
    val data: List<GenreTrack> = emptyList(),
    val error: DeezerError? = null
)

@Serializable
private data class GenreTrack(val album: GenreAlbumRef? = null)

@Serializable
private data class GenreAlbumRef(val id: Long? = null)

@Serializable
private data class GenreAlbum(
    val genres: GenreList? = null,
    val error: DeezerError? = null
)

@Serializable
private data class GenreList(val data: List<GenreName> = emptyList())

@Serializable
private data class GenreName(val name: String? = null)
