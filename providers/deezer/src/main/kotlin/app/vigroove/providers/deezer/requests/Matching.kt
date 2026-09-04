package app.vigroove.providers.deezer.requests

import java.text.Normalizer

/**
 * Utilidades de emparejamiento para no coger ciegamente el primer resultado de Deezer. El fallo típico:
 * buscar "Linda Eh" de Grupo Manía y que el primer hit sea el track en un **recopilatorio** ("Suavemente…Los
 * Éxitos") cuya carátula es de Elvis Crespo. Aquí se descartan recopilatorios/karaokes/remixes, se exige que
 * el artista coincida y se puntúa el parecido del título para quedarse con la portada del álbum correcto.
 */
internal object Matching {
    // Marcadores que delatan un recopilatorio, karaoke, remix o directo — evitamos su carátula si hay algo mejor.
    private val badMarkers = listOf(
        "exitos", "greatest hits", "hits", "best of", "lo mejor", "ultimate",
        "coleccion", "collection", "favoritas", "karaoke", "tribute", "popularizado", "made popular",
        "originally performed", "ameritz", "party tyme", "remix", "en vivo", "live at", "instrumental"
    )

    fun normalize(s: String?): String {
        val n = Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFKD)
            .replace("\\p{Mn}+".toRegex(), "") // quita tildes/marcas combinantes
            .lowercase()
        // \p{L}\p{N} (letras/números de CUALQUIER script), no [a-z0-9]: con el rango ASCII, un título/artista
        // en coreano/cirílico/griego/árabe quedaba VACÍO → titleScore=0 y artistMatches=false → las carátulas
        // no resolvían nunca. Se conservan los caracteres del script; ambos lados se normalizan igual, así comparan.
        return n.replace("[^\\p{L}\\p{N} ]".toRegex(), " ").replace("\\s+".toRegex(), " ").trim()
    }

    // Coincidencia por PALABRA (no subcadena): " hits " no matchea "hitsville", ni "ultimate" a "penultimate".
    private fun containsWord(haystack: String, word: String): Boolean =
        " $haystack ".contains(" ${word.trim()} ")

    /**
     * ¿El candidato tiene un marcador de recopilatorio/karaoke/remix que el usuario **NO** pidió? Se compara
     * contra la query: si el propio título buscado es "Greatest Hits" o "Instrumental", ese álbum es legítimo
     * y no se descarta. Así se evita el falso positivo que dejaba sin portada a discos reales de ese nombre.
     */
    fun hasUnwantedMarker(candidate: String?, query: String?): Boolean {
        val c = normalize(candidate)
        val q = normalize(query)
        return badMarkers.any { m -> containsWord(c, m) && !containsWord(q, m) }
    }

    /** El artista pedido y el del resultado coinciden si uno contiene al otro (tolera multi-artista/feat). */
    fun artistMatches(queryArtist: String?, resultArtist: String?): Boolean {
        val a = normalize(queryArtist)
        val b = normalize(resultArtist)
        if (a.isBlank() || b.isBlank()) return false
        return a.contains(b) || b.contains(a)
    }

    /** Fracción de palabras del título pedido presentes en el del resultado (0..1). */
    fun titleScore(queryTitle: String?, resultTitle: String?): Double {
        val q = normalize(queryTitle).split(" ").filter { it.isNotBlank() }.toSet()
        if (q.isEmpty()) return 0.0
        val r = normalize(resultTitle).split(" ").filter { it.isNotBlank() }.toSet()
        return q.count { it in r }.toDouble() / q.size
    }
}
