package app.vigroove.musicimport

import app.vigroove.core.database.models.Song
import app.vigroove.player.toPlayableItem
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.SearchBody
import app.vigroove.providers.innertube.requests.searchPage
import app.vigroove.providers.innertube.utils.from
import kotlinx.coroutines.delay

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
        val candidates: List<Innertube.SongItem> = emptyList(),
        /**
         * Por qué falló la BÚSQUEDA, si es que falló. `null` = la búsqueda fue bien (aunque no haya match).
         *
         * Existe porque antes no se distinguía: `runCatching { … }.getOrNull().orEmpty()` convertía
         * cualquier error —red, timeout, un JSON que no encaja— en una lista vacía, y la interfaz lo
         * enseñaba como "No candidates were found", que es lo mismo que dice cuando el tema no existe en
         * YouTube. Dos causas opuestas, un solo mensaje: imposible saber cuál te ha tocado.
         */
        val error: String? = null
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
            // `joinToString("")` y NO `", "`: los `authors` de Innertube son los *runs* del texto, y esos
            // YA traen los separadores como elementos propios (`splitBySeparator` corta por " • " pero deja
            // dentro las comas). Uniendo con ", " salía "A, , B", y ese texto alimenta directamente el
            // `artistMatch` del matcher: penalizaba al candidato correcto en cada tema con varios artistas.
            artists = authors?.joinToString("") { it.name.orEmpty() }.orEmpty(),
            album = album?.name,
            durationSecs = parseDurationSecs(durationText)
        )
    }

    /** Intentos de búsqueda por tema. El importador dispara [MATCH_CONCURRENCY] a la vez y YouTube puede
     *  cortar alguna; un fallo suelto no debería costarle el tema al usuario. */
    private const val ATTEMPTS = 3

    /**
     * Busca el tema en YouTube Music, reintentando si la búsqueda falla.
     *
     * El reintento **no** es por si acaso: importar una playlist son N búsquedas seguidas y en paralelo, y
     * basta con que una se tuerza para que el tema salga como si no existiera. Se distingue "la búsqueda
     * falló" (→ [MatchedTrack.error], reintentable) de "la búsqueda fue bien y no hay nada" (→ lista vacía
     * de verdad), que antes eran indistinguibles.
     *
     * Devuelve los items, o el motivo del fallo tras agotar los intentos.
     */
    private suspend fun search(query: String): Result<List<Innertube.SongItem>> {
        var last: Throwable? = null
        repeat(ATTEMPTS) { attempt ->
            // `runCatchingCancellable` por dentro: una cancelación NO se reintenta, se propaga.
            val page = Innertube.searchPage(
                body = SearchBody(query = query, params = Innertube.SearchFilter.Song.value),
                fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
            )
            val items = page?.getOrNull()?.items
            when {
                items != null -> return Result.success(items)
                // ÉXITO CON NULO no es "no hay resultados": es que la respuesta no traía la estantería y
                // la cadena de `?.` de `searchPage` se rompió. Antes esto caía en `.orEmpty()` y se
                // mostraba como "no existe el tema" — sin error, sin reintento y sin pista.
                page?.isSuccess == true -> last = IllegalStateException("YouTube returned no song shelf")
                else -> last = page?.exceptionOrNull() ?: IllegalStateException("Innertube returned nothing")
            }
            // Espera creciente: si YouTube está cortando por ráfaga, insistir al instante no ayuda.
            if (attempt < ATTEMPTS - 1) delay(400L * (attempt + 1))
        }
        return Result.failure(last ?: IllegalStateException("search failed"))
    }

    /** Busca en YouTube Music y devuelve el mejor match del [track], o sin match si nada convence. */
    suspend fun match(track: ImportedTrack): MatchedTrack {
        val query = "${track.artists} ${track.title}".trim()
        val result = search(query)
        result.exceptionOrNull()?.let { e ->
            return MatchedTrack(
                source = track,
                song = null,
                score = null,
                error = e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName ?: "search failed"
            )
        }
        val items = result.getOrNull().orEmpty().take(CANDIDATES)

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
