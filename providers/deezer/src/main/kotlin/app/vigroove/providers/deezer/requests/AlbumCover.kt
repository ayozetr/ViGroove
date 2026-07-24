package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Carátula de un álbum (`cover_xl`, 1000×1000) buscando por artista+título en Deezer (`/search/album`).
 *
 * Para el Grooveback: los álbumes derivados de reproducciones no traen `thumbnailUrl` → salían como cuadro
 * vacío. Se queda con el álbum cuyo **título** se parezca más al pedido (evitando recopilatorios), usando el
 * artista como desempate — así un álbum con artista principal distinto pero mismo título (p. ej. "Live From
 * Las Vegas") también se resuelve. Devuelve `null` si no hay nada razonable.
 */
suspend fun Deezer.albumCover(artist: String?, title: String?): String? {
    val cleanTitle = title?.trim().orEmpty()
    if (cleanTitle.isBlank()) return null
    val query = "${artist?.trim().orEmpty()} $cleanTitle".trim()

    return runCatchingCancellable {
        httpClient.get("/search/album") {
            parameter("limit", 15)
            parameter("q", query)
        }.body<AlbumSearch>().data
            .asSequence()
            .filter { it.coverXl?.isNotBlank() == true }
            .filterNot { Matching.hasBadMarker(it.title) }
            .filter { Matching.titleScore(cleanTitle, it.title) >= 0.75 }
            .maxByOrNull {
                Matching.titleScore(cleanTitle, it.title) +
                    if (Matching.artistMatches(artist, it.artist?.name)) 1.0 else 0.0
            }
            ?.coverXl
    }?.getOrNull()
}

@Serializable
private data class AlbumSearch(val data: List<AlbumResult> = emptyList())

@Serializable
private data class AlbumResult(
    val title: String? = null,
    val artist: AlbumArtist? = null,
    @SerialName("cover_xl")
    val coverXl: String? = null
)

@Serializable
private data class AlbumArtist(val name: String? = null)
