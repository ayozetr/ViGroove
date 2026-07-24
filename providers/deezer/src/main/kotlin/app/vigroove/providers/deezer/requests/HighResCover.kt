package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Caché en memoria por (artista|título): evita repetir la búsqueda al navegar A→B→A y protege del rate-limit
// de la API keyless (que al superar cuota devuelve HTTP 200 con `{"error":...}` → resultado vacío silencioso).
// "" = ya se buscó y no había nada (para no reintentar en bucle).
private val coverCache = ConcurrentHashMap<String, String>()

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
    coverCache[query]?.let { return it.ifEmpty { null } }

    val cover = runCatchingCancellable {
        httpClient.get("/search") {
            parameter("limit", 15)
            parameter("q", query)
        }.body<CoverSearch>().data
            .asSequence()
            .filter { it.album?.coverXl?.isNotBlank() == true }
            .filter { Matching.artistMatches(artist, it.artist?.name) }
            .filterNot {
                Matching.hasUnwantedMarker(it.album?.title, cleanTitle) ||
                    Matching.hasUnwantedMarker(it.title, cleanTitle)
            }
            // Umbral mínimo de parecido de título: sin esto, si nada matcheaba, se cogía el primer álbum del
            // artista (score 0) — un tema no relacionado. Coherente con el >= 0.75 de albumCover.
            .filter { Matching.titleScore(cleanTitle, it.title) >= 0.5 }
            .maxByOrNull { Matching.titleScore(cleanTitle, it.title) }
            ?.album?.coverXl
    }?.getOrNull()

    coverCache[query] = cover.orEmpty()
    return cover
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
