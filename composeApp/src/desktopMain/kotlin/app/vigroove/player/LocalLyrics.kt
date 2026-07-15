package app.vigroove.player

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * Letra de un tema **de la biblioteca local**, sacada del propio disco (sin red).
 *
 * Tiene sentido porque las descargas de música suelen traer la letra al lado: un fichero `.lrc` hermano
 * (sincronizado, con marcas de tiempo) y/o incrustada en el tag del audio. Se prefiere el `.lrc` porque
 * el tag suele llevar la versión plana (USLT), sin tiempos.
 *
 * Si no hay nada de esto, el reproductor sigue con la búsqueda online de siempre (LrcLib/KuGou).
 */
object LocalLyrics {

    /** Letra en crudo (formato LRC o texto plano) del fichero de [songId], o `null` si no hay. */
    fun forSong(songId: String): String? {
        if (!songId.startsWith("local:")) return null
        val file = File(songId.removePrefix("local:")).takeIf { it.isFile } ?: return null
        return sidecarLrc(file) ?: embeddedLyrics(file)
    }

    /** `Canción.lrc` junto a `Canción.mp3`: la letra SINCRONIZADA, que es la buena. */
    private fun sidecarLrc(file: File): String? = runCatching {
        File(file.parentFile, "${file.nameWithoutExtension}.lrc")
            .takeIf { it.isFile }
            ?.readText()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Letra incrustada en el tag del fichero (USLT/LYRICS); normalmente plana. */
    private fun embeddedLyrics(file: File): String? = runCatching {
        AudioFileIO.read(file).tag?.getFirst(FieldKey.LYRICS)?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
