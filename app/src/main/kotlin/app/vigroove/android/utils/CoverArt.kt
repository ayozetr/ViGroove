package app.vigroove.android.utils

import app.vigroove.providers.deezer.Deezer
import app.vigroove.providers.deezer.requests.albumCover
import app.vigroove.providers.deezer.requests.highResCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resuelve la MEJOR URL de portada para un tema, con el mismo orden que el reproductor de escritorio
 * (`CoverArt.forItem`):
 *
 * 1. **Portada propia reescalable** (YouTube Music, hosts `lh3`/`yt3`): se pide en grande y **gana**.
 *    Es la carátula de SU disco, así que nunca se equivoca de álbum. (En el escritorio esto es lo que hace
 *    que "Linda Eh" muestre la portada de "Esta De Moda": su portada propia YA es la del álbum.)
 * 2. **Portada del ÁLBUM del tema en Deezer** ([albumCover]) si se conoce el álbum: da la carátula del disco,
 *    igual que el escritorio. En el móvil la portada propia suele ser una miniatura cruda de `i.ytimg` (no
 *    reescalable) distinta de la del disco, así que se resuelve el álbum aparte.
 * 3. **Deezer por artista+título** ([highResCover]) como último recurso si no se conoce el álbum o no da nada.
 *
 * Antes Android llamaba a Deezer con `limit=1` y cogía el primer hit —a menudo un recopilatorio con carátula
 * ajena—, por eso salía la de un disco de Elvis Crespo en "Linda Eh" de Grupo Manía.
 */
object CoverArt {
    suspend fun resolve(
        artworkUri: String?,
        artist: String?,
        title: String?,
        size: Int,
        albumTitle: String? = null,
        albumArtist: String? = null,
        allowRemoteLookup: Boolean = true
    ): String? {
        // thumbnail() solo reescribe los hosts de YouTube Music; si cambia la URL es que se puede pedir
        // en grande → esa es la portada propia del tema, siempre acierta de álbum.
        val rescaled = artworkUri?.thumbnail(size)
        if (rescaled != null && rescaled != artworkUri) return rescaled

        if (!allowRemoteLookup) return rescaled

        val deezer = withContext(Dispatchers.IO) {
            // Primero la portada del álbum del tema (como el escritorio); si no se conoce el álbum o Deezer
            // no la encuentra, se cae a la búsqueda por artista+título.
            (if (!albumTitle.isNullOrBlank())
                runCatching { Deezer.albumCover(albumArtist ?: artist, albumTitle) }.getOrNull()
            else null)
                ?: runCatching { Deezer.highResCover(artist, title) }.getOrNull()
        }
        return deezer ?: rescaled
    }
}
