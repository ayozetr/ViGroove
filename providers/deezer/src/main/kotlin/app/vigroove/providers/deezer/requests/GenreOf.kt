package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap

// "artista|título" → género (o "" si no se encontró). Cacheado en memoria: el Grooveback resuelve los mismos
// temas top varias veces y esto son 2 peticiones por tema.
private val genreCache = ConcurrentHashMap<String, String>()

/**
 * Género de un tema, **inferido** vía Deezer, ya que YouTube no lo da: busca el tema, coge su álbum y
 * devuelve el primer género del álbum. Es una aproximación (el álbum puede tener un género genérico o
 * ninguno). Devuelve `null` si no hay título, si no encuentra nada o si falla la red.
 */
suspend fun Deezer.genreOf(artist: String?, title: String?): String? {
    val cleanTitle = title?.trim().orEmpty()
    if (cleanTitle.isBlank()) return null
    val key = "${artist?.trim().orEmpty()}|$cleanTitle"
    genreCache[key]?.let { return it.ifEmpty { null } }

    val genre = runCatchingCancellable {
        val albumId = httpClient.get("/search") {
            parameter("limit", 1)
            parameter("q", "${artist?.trim().orEmpty()} $cleanTitle".trim())
        }.body<GenreSearch>().data.firstOrNull()?.album?.id ?: return@runCatchingCancellable null

        httpClient.get("/album/$albumId").body<GenreAlbum>().genres?.data?.firstOrNull()?.name
            ?.takeIf { it.isNotBlank() }
    }?.getOrNull()

    genreCache[key] = genre.orEmpty()
    return genre
}

@Serializable
private data class GenreSearch(val data: List<GenreTrack> = emptyList())

@Serializable
private data class GenreTrack(val album: GenreAlbumRef? = null)

@Serializable
private data class GenreAlbumRef(val id: Long? = null)

@Serializable
private data class GenreAlbum(val genres: GenreList? = null)

@Serializable
private data class GenreList(val data: List<GenreName> = emptyList())

@Serializable
private data class GenreName(val name: String? = null)
