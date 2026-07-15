package app.vigroove.musicimport

import app.vigroove.core.database.models.Song
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.SearchBody
import app.vigroove.providers.innertube.requests.searchPage
import app.vigroove.providers.innertube.utils.from

/**
 * Empareja los temas resueltos por [MusicImport] con su equivalente en **YouTube Music** (Innertube),
 * que es de donde ViGroove reproduce. De las otras plataformas solo se usan los metadatos.
 */
object PlaylistImporter {

    /** Candidatos a puntuar por tema. Una sola búsqueda por tema (Innertube ya devuelve ~20). */
    private const val CANDIDATES = 12

    /** Por debajo de esta puntuación el match se marca como dudoso para que lo revises. */
    const val LOW_CONFIDENCE = 70.0

    /** Un tema de origen + el match encontrado (o ninguno) + el resto de candidatos, por si hay que corregirlo. */
    data class MatchedTrack(
        val source: ImportedTrack,
        val song: Innertube.SongItem?,
        val score: Double?,
        /** Todos los resultados de la búsqueda, los mejor puntuados primero (para elegir a mano). */
        val candidates: List<Innertube.SongItem> = emptyList()
    ) {
        val matched get() = song != null
        val lowConfidence get() = score != null && score < LOW_CONFIDENCE
    }

    /** "3:45" / "1:02:03" → segundos. */
    private fun parseDurationSecs(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val parts = text.split(':').map { it.trim().toIntOrNull() ?: return null }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]).toLong()
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toLong()
            else -> null
        }
    }

    private fun Innertube.SongItem.toCandidate(): TrackMatcher.Candidate? {
        val id = info?.endpoint?.videoId ?: return null
        return TrackMatcher.Candidate(
            id = id,
            title = info?.name.orEmpty(),
            artists = authors?.joinToString(", ") { it.name.orEmpty() }.orEmpty(),
            album = album?.name,
            durationSecs = parseDurationSecs(durationText)
        )
    }

    /** Busca en YouTube Music y devuelve el mejor match del [track], o sin match si nada convence. */
    suspend fun match(track: ImportedTrack): MatchedTrack {
        val query = "${track.artists} ${track.title}".trim()
        val items = runCatching {
            Innertube.searchPage(
                body = SearchBody(query = query, params = Innertube.SearchFilter.Song.value),
                fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
            )?.getOrNull()?.items
        }.getOrNull().orEmpty().take(CANDIDATES)

        val paired = items.mapNotNull { s -> s.toCandidate()?.let { it to s } }
        // Puntuación por candidato (los rechazados no puntúan): sirve para elegir el mejor Y para ordenar
        // la lista que se ofrece si el usuario quiere corregir el match a mano.
        val scores = paired.mapNotNull { (c, _) -> TrackMatcher.score(track, c)?.let { c.id to it } }.toMap()
        val ordered = paired.sortedByDescending { (c, _) -> scores[c.id] ?: -1.0 }.map { it.second }
        val best = TrackMatcher.bestMatch(track, paired.map { it.first })
            ?: return MatchedTrack(track, null, null, ordered)
        return MatchedTrack(
            source = track,
            song = paired.firstOrNull { it.first.id == best.candidate.id }?.second,
            score = best.score,
            candidates = ordered
        )
    }

    /** Fila de BD del tema emparejado (para guardarlo en una playlist local). */
    fun MatchedTrack.toSong(): Song? = song?.toPlayableItem()?.let { p ->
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
}
