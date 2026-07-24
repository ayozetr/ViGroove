package app.vigroove.player

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
            // Escritura atómica: se escribe a un `.tmp` ÚNICO y se renombra encima. Si el proceso muere a
            // mitad (p. ej. el shutdown hook de apagar el equipo), el `queue.tsv` anterior queda intacto en
            // vez de truncado. El tmp es único por llamada (createTempFile) porque `save` se llama desde
            // varios hilos (el colector de la cola, pause(), release()/shutdown-hook): con un nombre fijo,
            // dos guardados solapados escribían el MISMO fichero y el segundo move petaba o dejaba basura.
            val tmp = Files.createTempFile(file.parentFile.toPath(), "queue", ".tmp")
            try {
                Files.writeString(tmp, sb.toString())
                runCatching {
                    Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                }.onFailure {
                    // Algunos sistemas de ficheros no soportan ATOMIC_MOVE con REPLACE: move normal.
                    Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(tmp) // si el move tuvo éxito ya no existe; si falló, no dejamos huérfano
            }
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
