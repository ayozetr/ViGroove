package app.vigroove.musicimport

import app.vigroove.core.database.models.Song
import app.vigroove.player.toPlayableItem

// La única parte del import que es del escritorio: el modelo `Song` y el guardado cambian por plataforma,
// el resto (scraping, matcher) vive en `core:musicimport` y lo comparten las dos.

/** Fila de BD del tema emparejado (para guardarlo en una playlist local). */
fun PlaylistImporter.MatchedTrack.toSong(): Song? = song?.toPlayableItem()?.let { p ->
    Song(
        id = p.id,
        title = p.title ?: "",
        artistsText = p.artist,
        durationText = p.durationText,
        // La portada de ORIGEN suele ser mejor que la de YouTube (Deezer da `cover_xl` 1000×1000, y las
        // miniaturas de búsqueda de YT vienen a 60px y no siempre se pueden reescalar). Si la fuente no
        // trae portada (playlists de Spotify vía embed), se usa la de YouTube como respaldo.
        thumbnailUrl = source.coverUrl ?: p.artworkUrl,
        explicit = p.explicit
    )
}
