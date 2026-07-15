package app.vigroove.player

import java.io.File
import app.vigroove.core.data.AppDirs

/** Cola restaurada desde disco: temas + índice actual + posición (ms) del tema. */
data class RestoredQueue(val items: List<PlayableItem>, val index: Int, val positionMs: Long)

/**
 * Persistencia de la cola de reproducción (temas + índice + posición) en un TSV bajo
 * `$XDG_DATA_HOME/ViGroove/queue.tsv`. Permite **reanudar** donde se dejó al reabrir la app.
 * Formato: 1ª línea `index<TAB>positionMs`; luego una línea por tema con sus campos separados por TAB.
 */
object QueuePersistence {
    private val file: File by lazy {
        File(AppDirs.data, "queue.tsv")
    }

    fun save(items: List<PlayableItem>, index: Int, positionMs: Long) {
        runCatching {
            if (items.isEmpty()) {
                if (file.exists()) file.delete()
                return
            }
            val sb = StringBuilder()
            sb.append(index).append('\t').append(positionMs).append('\n')
            for (it in items) {
                sb.append(field(it.id)).append('\t')
                    .append(field(it.title)).append('\t')
                    .append(field(it.artist)).append('\t')
                    .append(field(it.artworkUrl)).append('\t')
                    .append(field(it.durationText)).append('\t')
                    .append(if (it.explicit) "1" else "0").append('\t')
                    .append(field(it.albumId)).append('\t')
                    .append(field(it.artistId)).append('\n')
            }
            file.writeText(sb.toString())
        }
    }

    fun load(): RestoredQueue? = runCatching {
        if (!file.exists()) return null
        val lines = file.readLines()
        if (lines.isEmpty()) return null
        val header = lines[0].split('\t')
        val index = header.getOrNull(0)?.toIntOrNull() ?: 0
        val positionMs = header.getOrNull(1)?.toLongOrNull() ?: 0L
        val items = lines.drop(1).mapNotNull { line ->
            val p = line.split('\t')
            val id = p.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            PlayableItem(
                id = id,
                title = p.getOrNull(1).orEmpty().ifEmpty { null },
                artist = p.getOrNull(2).orEmpty().ifEmpty { null },
                artworkUrl = p.getOrNull(3).orEmpty().ifEmpty { null },
                durationText = p.getOrNull(4).orEmpty().ifEmpty { null },
                explicit = p.getOrNull(5) == "1",
                albumId = p.getOrNull(6).orEmpty().ifEmpty { null },
                artistId = p.getOrNull(7).orEmpty().ifEmpty { null }
            )
        }
        if (items.isEmpty()) null
        else RestoredQueue(items, index.coerceIn(0, items.lastIndex), positionMs)
    }.getOrNull()

    private fun field(s: String?): String =
        s?.replace('\t', ' ')?.replace('\n', ' ')?.replace('\r', ' ') ?: ""
}
