package app.vigroove.android.utils

import androidx.compose.runtime.mutableStateMapOf
import java.io.File

/**
 * Qué portada se eligió para cada canción, para que sea la misma en todas partes y también tras reiniciar.
 *
 * Solo la dirección: la imagen ya la guarda Coil. Va en una línea `id<TAB>url` por canción, y si el sistema borra
 * el fichero al hacer sitio, se vuelve a buscar y ya está.
 */
internal class CoverStore(private val limit: Int = 5_000) {
    // De Compose para que las pantallas se repinten solas al llegar una portada.
    private val covers = mutableStateMapOf<String, String>()

    operator fun get(id: String): String? = covers[id]

    /** Gana la primera que se eligió: devuelve la que queda y si es nueva. */
    @Synchronized
    fun put(id: String, url: String): Pair<String, Boolean> {
        covers[id]?.let { return it to false }
        covers[id] = url
        return url to true
    }

    fun load(file: File) {
        val saved = file.takeIf { it.exists() }?.readLines().orEmpty()
        val valid = saved.mapNotNull(::parse).toMap()
        val kept = valid.entries.toList().takeLast(limit)

        kept.forEach { (id, url) -> put(id, url) }
        if (kept.size < saved.size) file.writeText(kept.joinToString("") { (id, url) -> line(id, url) })
    }

    fun append(file: File, id: String, url: String) = file.appendText(line(id, url))

    private fun line(id: String, url: String) = "$id\t$url\n"

    // Una línea a medias (la app se cerró escribiendo) se descarta.
    private fun parse(line: String) = line.split('\t')
        .takeIf { it.size == 2 && it[0].isNotBlank() && it[1].startsWith("https://") }
        ?.let { (id, url) -> id to url }
}
