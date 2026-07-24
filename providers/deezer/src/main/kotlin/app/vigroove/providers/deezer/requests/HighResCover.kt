package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Carátula en alta resolución (`cover_xl`, 1000×1000) para artista+título, buscando en Deezer.
 *
 * NO coge el primer resultado a ciegas: eso metía la carátula de un recopilatorio ajeno (p. ej. "Linda Eh"
 * de Grupo Manía salía con la portada de un disco de Elvis Crespo). En su lugar pide varios resultados y se
 * queda con el mejor que (1) sea del **mismo artista**, (2) NO sea recopilatorio/karaoke/remix/directo y
 * (3) tenga el título más parecido. Si nada cuadra devuelve `null` y el llamador conserva su portada.
 */
suspend fun Deezer.highResCover(artist: String?, title: String?): String? {
    val cleanTitle = title?.trim().orEmpty()
    if (cleanTitle.isBlank()) return null
    val query = "${artist?.trim().orEmpty()} $cleanTitle".trim()

    return runCatchingCancellable {
        httpClient.get("/search") {
            parameter("limit", 15)
            parameter("q", query)
        }.body<CoverSearch>().data
            .asSequence()
            .filter { it.album?.coverXl?.isNotBlank() == true }
            .filter { Matching.artistMatches(artist, it.artist?.name) }
            .filterNot { Matching.hasBadMarker(it.album?.title) || Matching.hasBadMarker(it.title) }
            .maxByOrNull { Matching.titleScore(cleanTitle, it.title) }
            ?.album?.coverXl
    }?.getOrNull()
}

@Serializable
private data class CoverSearch(val data: List<CoverTrack> = emptyList())

@Serializable
private data class CoverTrack(
    val title: String? = null,
    val artist: CoverArtist? = null,
    val album: CoverAlbum? = null
)

@Serializable
private data class CoverArtist(val name: String? = null)

@Serializable
private data class CoverAlbum(
    val title: String? = null,
    @SerialName("cover_xl")
    val coverXl: String? = null
)
