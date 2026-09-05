package app.vigroove.musicimport

import app.vigroove.musicimport.TextSimilarity.fuzzyRatio
import app.vigroove.musicimport.TextSimilarity.slug
import kotlin.math.exp
import kotlin.math.min

/**
 * Puntúa candidatos de YouTube Music para un tema importado de otra plataforma.
 *
 * Combina similitud difusa de **título** y **artista** con una penalización por diferencia de
 * **duración**, y descarta la grabación equivocada (directo/remix/cover…) con una lista de palabras
 * prohibidas. Devuelve el mejor candidato que supere los umbrales, o nada si ninguno convence.
 *
 * Aprovecha que aquí se busca en YouTube *Music* (Innertube) y no en YouTube a secas:
 * - El candidato trae **artista y álbum estructurados**, así que el artista se compara directamente en
 *   vez de adivinarlo del nombre del canal y del título.
 * - La duración **afina pero no domina** (ver [score]): los resultados de YT Music son canciones, sin
 *   las intros/outros de los vídeos oficiales, así que ya es de por sí una señal más fiable.
 * - El **álbum** se usa como pequeño desempate entre versiones (álbum vs recopilatorio/single).
 */
object TrackMatcher {

    /** Un candidato de YouTube Music ya normalizado (evita acoplar el scorer a Innertube). */
    data class Candidate(
        val id: String,
        val title: String,
        val artists: String,
        val album: String?,
        val durationSecs: Long?
    )

    data class Scored(val candidate: Candidate, val score: Double)

    /** Marca una grabación DISTINTA a la del álbum: se penaliza si el candidato la trae y el tema no. */
    private val FORBIDDEN_WORDS = listOf(
        "remix", "remastered", "live", "acoustic", "8d", "concert", "acapella",
        "slowed", "instrumental", "cover", "karaoke", "bassboost", "bass boost",
        "reverb", "sped up", "nightcore", "mashup", "tribute"
    )

    // Umbrales de aceptación: por debajo de cualquiera de ellos, el candidato se descarta.
    private const val MIN_NAME = 60.0
    private const val MIN_ARTIST = 60.0
    private const val MIN_TIME = 25.0

    // "feat. X" / "ft. X": artista secundario que la fuente añade al crédito pero YouTube suele omitir.
    private val FEAT_RE = Regex("""\s*[(\[]?\s*\b(?:feat\.?|ft\.?|featuring)\s.+$""", RegexOption.IGNORE_CASE)

    // Separadores entre artistas colaboradores ("A, B & C" / "A x B").
    private val ARTIST_SPLIT_RE = Regex("""\s*(?:,|&|/|\bx\b)\s*""", RegexOption.IGNORE_CASE)

    /** 15 puntos por cada palabra prohibida que trae el candidato y el tema no pedía. */
    private fun forbiddenPenalty(candTitleSlug: String, trackTitleSlug: String): Double {
        // Comparación por PALABRA, no por subcadena: con `contains` a secas, "Alive" contenía "live" (y no se
        // penalizaba un directo real), y "Discover" disparaba "cover" por error. Se rodea de espacios y se busca
        // " palabra " — vale igual para las entradas de una palabra y las de dos ("bass boost", "sped up").
        val cand = " $candTitleSlug "
        val track = " $trackTitleSlug "
        var penalty = 0.0
        for (word in FORBIDDEN_WORDS) {
            val w = slug(word)
            if (w.isNotEmpty() && cand.contains(" $w ") && !track.contains(" $w ")) penalty += 15.0
        }
        return penalty
    }

    /** Similitud de título (descontando el crédito "feat. X", que no es parte del nombre). */
    fun nameMatch(trackTitle: String, candTitle: String): Double {
        val t = slug(FEAT_RE.replace(trackTitle, ""))
        val c = slug(candTitle)
        var best = fuzzyRatio(t, c)
        // Algunos títulos vienen como "Artista - Título (…)": compara también contra la cola.
        if (candTitle.contains(" - ")) best = maxOf(best, fuzzyRatio(t, slug(candTitle.substringAfter(" - "))))
        return maxOf(0.0, best - forbiddenPenalty(c, t))
    }

    /** Porcentaje de tokens del artista que aparecen en el candidato. */
    private fun coverage(artistSlug: String, candTokens: Set<String>): Double {
        val toks = artistSlug.split(' ').filter { it.isNotEmpty() }
        if (toks.isEmpty()) return 0.0
        return 100.0 * toks.count { it in candTokens } / toks.size
    }

    /**
     * Cuánto encajan los artistas del tema con los del candidato. Una subida de una colaboración suele
     * acreditar solo al artista principal, así que se puntúa el crédito completo Y el principal solo,
     * y se toma el mejor.
     */
    fun artistMatch(trackArtists: String, candArtists: String, candTitle: String): Double {
        val cleaned = FEAT_RE.replace(trackArtists, "")
        val artistSlug = slug(cleaned)
        if (artistSlug.isEmpty()) return 0.0
        val candTokens = slug("$candArtists $candTitle").split(' ').filter { it.isNotEmpty() }.toSet()
        val primarySlug = slug(ARTIST_SPLIT_RE.split(cleaned).firstOrNull().orEmpty())
        // Cuentas/marcas que pegan el nombre ("ElAlfaElJefeTV", "DrakeVEVO"): los tokens no cuadran, pero el
        // artista sin espacios va **al principio** del nombre del canal. Se usa `startsWith`, no `contains`:
        // con `contains`, "adele" (5) casaba dentro de "madeleinepeyroux" y forzaba un 100 al artista erróneo.
        val blob = slug(candArtists).replace(" ", "")
        for (variant in listOf(artistSlug, primarySlug)) {
            val despaced = variant.replace(" ", "")
            if (despaced.length >= 5 && blob.startsWith(despaced)) return 100.0
        }
        return maxOf(
            coverage(artistSlug, candTokens),
            coverage(primarySlug, candTokens),
            fuzzyRatio(artistSlug, slug(candArtists))
        )
    }

    /** Cercanía de duración: `exp(-0.1·|Δs|)·100`. Neutra (100) si alguna es desconocida. */
    fun timeMatch(trackSecs: Double?, candSecs: Double?): Double {
        if (trackSecs == null || trackSecs <= 0 || candSecs == null || candSecs <= 0) return 100.0
        return exp(-0.1 * kotlin.math.abs(trackSecs - candSecs)) * 100
    }

    /** Puntuación 0–100 de un candidato, o `null` si se rechaza. */
    fun score(track: ImportedTrack, cand: Candidate): Double? {
        val nm = nameMatch(track.title, cand.title)
        val am = artistMatch(track.artists, cand.artists, cand.title)
        val trackSecs = track.durationMs?.let { it / 1000.0 }
        val tm = timeMatch(trackSecs, cand.durationSecs?.toDouble())

        // Un acierto casi exacto de nombre+artista no debería caerse por un desfase de duración (un
        // vídeo oficial mete intro/outro). Cuanto más fuertes nombre+artista, menos filtra la duración.
        val minTime = when {
            nm >= 90 && am >= 90 -> 0.5

            // ~50 s de tolerancia: mismo tema, otro corte
            nm >= 85 && am >= 85 -> 10.0

            else -> MIN_TIME
        }
        if (nm < MIN_NAME || am < MIN_ARTIST || tm < minTime) return null

        // Nombre y artista mandan; la duración afina sin llegar a dominar (un acierto perfecto de
        // título+artista no debe hundirse porque el corte dure unos segundos más).
        val base = 0.45 * nm + 0.35 * am + 0.20 * tm
        // Desempate por álbum: ayuda a elegir entre la versión del álbum y un recopilatorio/single.
        val albumBonus = if (!track.album.isNullOrBlank() && !cand.album.isNullOrBlank())
            fuzzyRatio(slug(track.album), slug(cand.album)) / 100.0 * 5.0 else 0.0
        return min(base + albumBonus, 100.0)
    }

    /** El candidato con mejor puntuación que supere los umbrales, o `null` si ninguno vale. */
    fun bestMatch(track: ImportedTrack, candidates: List<Candidate>): Scored? =
        candidates.mapNotNull { c -> score(track, c)?.let { Scored(c, it) } }.maxByOrNull { it.score }
}
