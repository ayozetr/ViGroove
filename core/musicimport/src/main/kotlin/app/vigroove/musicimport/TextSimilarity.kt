package app.vigroove.musicimport

import java.text.Normalizer

/**
 * Similitud difusa de texto para el matcher de import ([TrackMatcher]).
 *
 * [ratio] implementa el algoritmo **Ratcliff/Obershelp** ("gestalt pattern matching"), equivalente a
 * `difflib.SequenceMatcher(None, a, b).ratio()` de Python. Ojo: NO es Levenshtein — usar distancia de
 * edición daría puntuaciones distintas y descuadraría los umbrales calibrados del matcher.
 *
 * Nota: Python aplica un "autojunk" (descarta elementos muy frecuentes) solo cuando la secuencia mide
 * ≥200 caracteres. Aquí comparamos títulos/artistas (mucho más cortos), así que nunca se activaría:
 * se omite a propósito.
 */
internal object TextSimilarity {

    /** Glifos con los que los artistas estilizan letras ("rang€ rov€r", "A$AP", "Ke$ha"). */
    private val LOOKALIKES = mapOf(
        '€' to 'e',
        '$' to 's',
        '@' to 'a',
        '£' to 'l',
        '¥' to 'y',
        'ø' to 'o',
        'ł' to 'l',
        'đ' to 'd'
    )
    private val COMBINING_MARKS = Regex("\\p{Mn}+")

    // Letras y números de CUALQUIER alfabeto: con `[^a-z0-9]` un título en cirílico, japonés o árabe quedaba
    // vacío, puntuaba 0 y no se importaba nunca. `Mc` son las vocales de escrituras como el devanagari, que
    // van detrás de su consonante y sin las que cada palabra se partiría en trozos.
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}\\p{Mc}]+")
    private val SPACES = Regex("\\s+")

    /** Minúsculas, sin acentos ni símbolos, en su propio alfabeto: cadena de tokens comparable. */
    fun slug(text: String): String {
        val folded = buildString { for (c in text) append(LOOKALIKES[c] ?: c) }
        val deaccented = COMBINING_MARKS.replace(Normalizer.normalize(folded, Normalizer.Form.NFKD), "")
        return SPACES.replace(NON_ALNUM.replace(deaccented.lowercase(), " "), " ").trim()
    }

    private fun tokens(s: String) = s.split(' ').filter { it.isNotEmpty() }

    /** Ratio 0–1 de Ratcliff/Obershelp: `2 * coincidencias / (len(a) + len(b))`. */
    fun ratio(a: String, b: String): Double {
        val total = a.length + b.length
        if (total == 0) return 1.0
        return 2.0 * matchCount(a, b) / total
    }

    /**
     * Suma de los bloques coincidentes: busca el bloque común más largo y recurre a izquierda y
     * derecha (igual que `get_matching_blocks` de Python, pero con pila en vez de recursión).
     */
    private fun matchCount(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        // Índice posición→carácter de b (el `b2j` de Python).
        val b2j = HashMap<Char, MutableList<Int>>()
        for (i in b.indices) b2j.getOrPut(b[i]) { ArrayList() }.add(i)

        var total = 0
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, a.length, 0, b.length))
        while (stack.isNotEmpty()) {
            val (alo, ahi, blo, bhi) = stack.removeLast()
            val m = longestMatch(a, b2j, alo, ahi, blo, bhi)
            val i = m[0]
            val j = m[1]
            val k = m[2]
            if (k > 0) {
                total += k
                if (alo < i && blo < j) stack.addLast(intArrayOf(alo, i, blo, j))
                if (i + k < ahi && j + k < bhi) stack.addLast(intArrayOf(i + k, ahi, j + k, bhi))
            }
        }
        return total
    }

    /** Bloque común más largo dentro de las ventanas dadas → `[inicioA, inicioB, longitud]`. */
    // Los `continue`/`break` son los del algoritmo original de difflib (`longest_match`): ahí es donde
    // acota la ventana de búsqueda. Reescribirlo sin saltos lo haría más lento y menos reconocible
    // frente a la implementación de referencia.
    @Suppress("LoopWithTooManyJumpStatements")
    private fun longestMatch(
        a: String,
        b2j: Map<Char, List<Int>>,
        alo: Int,
        ahi: Int,
        blo: Int,
        bhi: Int
    ): IntArray {
        var besti = alo
        var bestj = blo
        var bestsize = 0
        var j2len = HashMap<Int, Int>()
        for (i in alo until ahi) {
            val newj2len = HashMap<Int, Int>()
            for (j in b2j[a[i]].orEmpty()) {
                if (j < blo) continue
                if (j >= bhi) break
                val k = (j2len[j - 1] ?: 0) + 1
                newj2len[j] = k
                if (k > bestsize) {
                    besti = i - k + 1
                    bestj = j - k + 1
                    bestsize = k
                }
            }
            j2len = newj2len
        }
        return intArrayOf(besti, bestj, bestsize)
    }

    /**
     * Ratio de conjunto de tokens (estilo fuzzywuzzy), 0–1. Propiedad clave: si los tokens de una
     * cadena son subconjunto de la otra, puntúa ~1.0 — así "despecha" sigue casando con
     * "ROSALÍA - DESPECHÁ (Official Video)".
     */
    fun tokenSetRatio(a: String, b: String): Double {
        val t1 = tokens(a).toSet()
        val t2 = tokens(b).toSet()
        if (t1.isEmpty() || t2.isEmpty()) return 0.0
        val inter = (t1 intersect t2).sorted().joinToString(" ")
        val combined1 = (inter + " " + (t1 - t2).sorted().joinToString(" ")).trim()
        val combined2 = (inter + " " + (t2 - t1).sorted().joinToString(" ")).trim()
        return maxOf(ratio(inter, combined1), ratio(inter, combined2), ratio(combined1, combined2))
    }

    /** Similitud difusa 0–100: el máximo entre directa, por tokens ordenados y de conjunto. */
    fun fuzzyRatio(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val direct = ratio(a, b)
        val token = ratio(tokens(a).sorted().joinToString(" "), tokens(b).sorted().joinToString(" "))
        return maxOf(direct, token, tokenSetRatio(a, b)) * 100
    }
}
