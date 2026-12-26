package app.vigroove.player

import app.vigroove.android.utils.thumbnail
import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.deezer.requests.highResCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resuelve la carátula en ALTA RESOLUCIÓN (1000x1000) usando la API keyless de Deezer
 * (`api.deezer.com/search` → `album.cover_xl`), ya que las miniaturas de YouTube suelen
 * verse pixeladas en el player. Cachea por artista+título y usa el cliente HTTP del JDK.
 */
object CoverArt {
    // El cliente HTTP, la caché y el parseo los pone ahora `providers:deezer` (ver `highRes`): tenía su
    // propia copia de los tres, con timeouts y caché aparte de los del provider.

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

    /**
     * Carátula en alta resolución por artista+título, **con el matcher verificado** de `providers:deezer`.
     *
     * Antes esto era una búsqueda propia con `limit=1` que se quedaba con el primer resultado. Ese es
     * exactamente el fallo que en Android puso la portada de un recopilatorio de Elvis Crespo en "Linda Eh"
     * de Grupo Manía: `/search` devuelve recopilatorios y karaokes antes que el disco bueno. `highResCover`
     * ya exige que coincida el artista, descarta marcadores de recopilatorio y puntúa el parecido del
     * título — estaba escrito y probado, y el escritorio no lo usaba.
     */
    suspend fun highRes(artist: String?, title: String?): String? = withContext(Dispatchers.IO) {
        if (title?.trim().isNullOrBlank()) return@withContext null
        runCatching { Deezer.highResCover(artist, title) }.getOrNull()
    }
}
