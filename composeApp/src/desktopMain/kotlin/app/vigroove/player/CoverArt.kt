package app.vigroove.player

import app.vigroove.android.utils.thumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.time.Duration
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Resuelve la carátula en ALTA RESOLUCIÓN (1000x1000) usando la API keyless de Deezer
 * (`api.deezer.com/search` → `album.cover_xl`), ya que las miniaturas de YouTube suelen
 * verse pixeladas en el player. Cachea por artista+título y usa el cliente HTTP del JDK.
 */
object CoverArt {
    // CON timeouts: `http.send` es bloqueante y `withContext(Dispatchers.IO)` NO puede interrumpirlo. Sin
    // esto, un Deezer lento dejaba el spinner de la portada girando para siempre, se quedaba un hilo IO
    // atascado por tema, y bloqueaba el bucle de envío de Discord (que también llama aquí).
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build()
    // Acotada: ver `lruCache`. Antes crecía sin tope durante toda la sesión.
    private val cache = lruCache<String, String>(maxSize = 500)
    private val coverRegex = Regex("\"cover_xl\":\"(.*?)\"")

    /** Lado de la portada grande (player/mini-player). El `cover_xl` de Deezer también es 1000×1000. */
    private const val BIG_COVER_SIZE = 1200

    /**
     * Portada de un tema, en este orden:
     *
     * 1. **Fichero local con carátula propia** → esa manda y no se toca (la extrae el escáner del MP3/FLAC).
     *    Si no tiene ninguna, se busca online solo si el ajuste "buscar portadas para archivos locales" está.
     * 2. **La portada del PROPIO tema pedida en grande**, si su URL es reescalable (las de YouTube lo son).
     *    Es la de SU disco, así que siempre acierta de álbum.
     * 3. **Deezer** ([highRes]) como último recurso: da buena resolución pero busca por artista+título con
     *    `limit=1` y **puede devolver otra edición del disco** — es lo que ponía la portada de "Fitografía"
     *    en temas sueltos de Fito. Solo se usa cuando no hay nada mejor.
     *
     * Devuelve `null` = "no hay nada mejor que lo que ya tienes" (quien llama se queda con lo suyo).
     */
    suspend fun forItem(id: String, artist: String?, title: String?, artworkUrl: String?): String? {
        if (id.startsWith("local:")) {
            if (!artworkUrl.isNullOrBlank()) return artworkUrl // la del fichero manda
            if (!app.vigroove.desktop.data.LibraryPreferences.fetchLocalCovers) return null
            return highRes(artist, title)
        }
        // `thumbnail()` solo reescribe los hosts de YouTube; si devuelve algo distinto es que se puede pedir
        // en grande, y entonces no hace falta preguntarle a nadie.
        artworkUrl?.thumbnail(BIG_COVER_SIZE)?.takeIf { it != artworkUrl }?.let { return it }
        return highRes(artist, title)
    }

    suspend fun highRes(artist: String?, title: String?): String? = withContext(Dispatchers.IO) {
        val t = title?.trim().orEmpty()
        if (t.isBlank()) return@withContext null
        val query = "${artist?.trim().orEmpty()} $t".trim()
        cache[query]?.let { return@withContext it.ifEmpty { null } }
        val cover = try {
            val url = "https://api.deezer.com/search?limit=1&q=" + URLEncoder.encode(query, "UTF-8")
            val request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(6))
                .GET()
                .build()
            val body = http.send(request, HttpResponse.BodyHandlers.ofString()).body()
            coverRegex.find(body)?.groupValues?.get(1)?.replace("\\/", "/")
        } catch (e: Exception) {
            // Fallo transitorio (timeout, host caído): NO se cachea, para reintentar en la próxima. Cachear ""
            // aquí dejaba el tema sin portada TODA la sesión por un corte de red puntual.
            return@withContext null
        }
        cache[query] = cover ?: "" // solo se llega aquí si la petición fue OK (con o sin portada)
        cover
    }
}
