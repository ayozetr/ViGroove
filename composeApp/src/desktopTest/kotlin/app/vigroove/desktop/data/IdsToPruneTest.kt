package app.vigroove.desktop.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class IdsToPruneTest {
    private val root = File("/musica").absoluteFile

    private fun id(path: String) = "local:" + File(root, path).path

    /** Las carpetas que no aparecen en [folders] no se pueden leer (o no existen). */
    private fun prune(
        known: List<String>,
        found: List<String>,
        folders: Map<String, Set<String>>,
        excluded: List<String> = emptyList(),
        complete: Boolean = true
    ) = idsToPrune(
        root = root,
        knownIds = known.map(::id),
        foundIds = found.mapTo(mutableSetOf(), ::id),
        excludedIds = excluded.mapTo(mutableSetOf(), ::id),
        scanComplete = complete,
        list = { dir -> folders[dir.relativeTo(root).invariantSeparatorsPath] }
    )

    @Test
    fun `quita el fichero borrado y conserva el que sigue`() {
        val gone = prune(
            known = listOf("a.mp3", "b.mp3"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3"))
        )
        assertEquals(listOf(id("b.mp3")), gone)
    }

    @Test
    fun `quita los temas de una carpeta borrada entera`() {
        val gone = prune(
            known = listOf("a.mp3", "disco/cd1/b.mp3"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3"))
        )
        assertEquals(listOf(id("disco/cd1/b.mp3")), gone)
    }

    @Test
    fun `con el disco sin montar la raiz esta vacia y no se borra nada`() {
        val gone = prune(known = listOf("a.mp3", "disco/b.mp3"), found = emptyList(), folders = mapOf("" to emptySet()))
        assertEquals(emptyList(), gone)
    }

    @Test
    fun `si no se ha podido leer todo no se borra nada`() {
        val gone = prune(
            known = listOf("a.mp3", "b.mp3"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3")),
            complete = false
        )
        assertEquals(emptyList(), gone)
    }

    @Test
    fun `un disco sin montar dentro de la biblioteca conserva sus temas`() {
        val gone = prune(
            known = listOf("a.mp3", "nas/b.mp3", "nas/disco/c.mp3"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3", "nas"), "nas" to emptySet())
        )
        assertEquals(emptyList(), gone)
    }

    @Test
    fun `un enlace roto o una carpeta ilegible conservan sus temas`() {
        val gone = prune(
            known = listOf("a.mp3", "enlace/b.mp3", "c.mp3"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3", "enlace", "c.mp3"))
        )
        assertEquals(emptyList(), gone)
    }

    @Test
    fun `lo excluido a proposito si se quita`() {
        val gone = prune(
            known = listOf("a.mp3", "PTT-1.opus"),
            found = listOf("a.mp3"),
            folders = mapOf("" to setOf("a.mp3", "PTT-1.opus")),
            excluded = listOf("PTT-1.opus")
        )
        assertEquals(listOf(id("PTT-1.opus")), gone)
    }
}
