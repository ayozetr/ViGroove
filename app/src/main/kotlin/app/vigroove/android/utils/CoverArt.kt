package app.vigroove.android.utils

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.deezer.requests.highResCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resuelve la MEJOR URL de portada para un tema, con el mismo orden que el reproductor de escritorio
 * (`CoverArt.forItem`):
 *
 * 1. **Portada propia reescalable** (YouTube Music, hosts `lh3`/`yt3`): se pide en grande y **gana**.
 *    Es la carátula de SU disco, así que nunca se equivoca de álbum.
 * 2. **Deezer** ([highResCover]) SOLO como último recurso, cuando la portada propia NO es reescalable
 *    (miniatura cruda de `i.ytimg`, ~120px). Deezer busca por artista+título con `limit=1` y puede
 *    devolver otra edición o un recopilatorio con carátula ajena, así que jamás debe pisar la opción 1.
 *
 * Antes Android llamaba a Deezer **siempre** y lo prefería sobre la portada propia; por eso salía la
 * carátula de un recopilatorio de Elvis Crespo en "Linda Eh" de Grupo Manía, que ya tenía buena portada.
 */
object CoverArt {
    suspend fun resolve(
        artworkUri: String?,
        artist: String?,
        title: String?,
        size: Int,
        allowRemoteLookup: Boolean = true
    ): String? {
        // thumbnail() solo reescribe los hosts de YouTube Music; si cambia la URL es que se puede pedir
        // en grande → esa es la portada propia del tema, siempre acierta de álbum.
        val rescaled = artworkUri?.thumbnail(size)
        if (rescaled != null && rescaled != artworkUri) return rescaled

        if (!allowRemoteLookup) return rescaled

        val deezer = withContext(Dispatchers.IO) {
            runCatching { Deezer.highResCover(artist, title) }.getOrNull()
        }
        return deezer ?: rescaled
    }
}
