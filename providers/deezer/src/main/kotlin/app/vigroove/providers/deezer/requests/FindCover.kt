package app.vigroove.providers.deezer.requests

import app.vigroove.providers.deezer.Deezer

/**
 * La carátula del álbum de una canción o, si no se conoce el álbum o no aparece, la que salga por artista y título.
 *
 * Un fallo NO es lo mismo que "no hay": si no se pudo preguntar por el álbum tampoco se prueba con el título, que
 * puede dar la de otro disco, y quien llama sabe que tiene que volver a intentarlo.
 */
suspend fun Deezer.findCover(
    artist: String?,
    title: String?,
    albumArtist: String? = artist,
    albumTitle: String? = null
): Result<String?> {
    val album = albumCoverLookup(albumArtist, albumTitle)
    return if (album.isFailure || album.getOrNull() != null) album else highResCoverLookup(artist, title)
}
