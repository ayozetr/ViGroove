package app.vigroove.desktop.data

import app.vigroove.core.database.models.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import app.vigroove.core.data.AppDirs
import app.vigroove.core.data.VoiceNotes

/**
 * Escanea una carpeta de música local y registra cada fichero como `Song(id = "local:<ruta>")` en Room,
 * para la pestaña "Local" de la Home. Lee tags con jaudiotagger (título/artista/duración).
 */
object LocalLibraryScanner {
    private val audioExts = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "aiff", "aif")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Carátulas extraídas de dentro de los ficheros, volcadas aquí para poder referenciarlas por URL. */
    private val coverCacheDir: File by lazy {
        AppDirs.migrateFromData("local_covers")
    }

    /**
     * Escanea [folderPath] y **sincroniza** la biblioteca local: añade/refresca lo que hay y **quita lo que
     * ya no está** en disco. Si la carpeta no existe (disco desmontado, ruta borrada) no hace NADA — así un
     * fallo de montaje no se lleva por delante la biblioteca entera.
     */
    fun scan(folderPath: String) {
        val root = File(folderPath).takeIf { it.isDirectory } ?: return
        scope.launch {
            val found = mutableSetOf<String>()
            val batch = mutableListOf<Song>()
            root.walkTopDown()
                .filter { it.isFile && it.extension.lowercase() in audioExts }
                // Fuera las notas de voz: los audios de WhatsApp son `.opus`, que es formato de música
                // legítimo, así que la extensión no sirve para distinguirlos — ver [VoiceNotes].
                .filter { !VoiceNotes.isVoiceNote(it.name, it.absolutePath) }
                .forEach { file ->
                    val id = "local:${file.absolutePath}"
                    found += id
                    val tags = readTags(file)
                    val duration = tags.seconds?.takeIf { it > 0 }
                        ?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
                    batch += Song(
                        id = id,
                        title = tags.title ?: file.nameWithoutExtension,
                        artistsText = tags.artist,
                        durationText = duration,
                        thumbnailUrl = tags.cover ?: siblingCoverFor(file)
                    )
                    // Por lotes, no tema a tema: cada canción eran DOS escrituras sin transacción, cada una
                    // en su propia corrutina. El lote acota además la memoria — una biblioteca enorme no se
                    // acumula entera antes de escribir nada, y la pestaña Local se va poblando al escanear.
                    if (batch.size >= BATCH_SIZE) {
                        Database.upsertScannedSongs(batch.toList())
                        batch.clear()
                    }
                }
            if (batch.isNotEmpty()) Database.upsertScannedSongs(batch.toList())
            // Los que estaban en la BD y ya no aparecen = ficheros borrados/movidos → fuera.
            Database.pruneLocalSongs(root.absolutePath, found)
        }
    }

    /** Temas por transacción al escanear. Ni tan pocos que no compense, ni tantos que retengan memoria. */
    private const val BATCH_SIZE = 200

    private data class Tags(val title: String?, val artist: String?, val seconds: Int?, val cover: String?)

    private fun readTags(file: File): Tags = try {
        val audio = AudioFileIO.read(file)
        val tag = audio.tag
        Tags(
            title = tag?.getFirst(FieldKey.TITLE)?.takeIf { it.isNotBlank() },
            artist = tag?.getFirst(FieldKey.ARTIST)?.takeIf { it.isNotBlank() },
            seconds = audio.audioHeader?.trackLength,
            cover = embeddedCoverFor(file, tag)
        )
    } catch (_: Exception) {
        Tags(null, null, null, null)
    }

    /**
     * Carátula **incrustada** en el fichero (lo habitual en MP3/FLAC). Coil no sabe leer bytes de un tag, así
     * que se vuelca una vez a [coverCacheDir] y se referencia por `file://`. El nombre depende de la ruta y
     * del tamaño del fichero, así que no se re-extrae en cada escaneo (y se refresca si el fichero cambia).
     */
    private fun embeddedCoverFor(file: File, tag: Tag?): String? = try {
        val bytes = tag?.firstArtwork?.binaryData?.takeIf { it.isNotEmpty() }
        if (bytes == null) null else {
            // Nombre por SHA-1 de la ruta (no hashCode(), de 32 bits y colisionable → dos ficheros distintos
            // podían compartir `.img` y salir con la carátula equivocada) + tamaño (refresco si el fichero cambia).
            val key = java.security.MessageDigest.getInstance("SHA-1")
                .digest(file.absolutePath.toByteArray()).joinToString("") { "%02x".format(it) }
            val out = File(coverCacheDir, "${key}_${file.length()}.img")
            if (!out.exists()) out.writeBytes(bytes)
            out.toURI().toString()
        }
    } catch (_: Throwable) {
        null
    }

    /** Respaldo: un cover.jpg/folder.jpg/front.jpg junto al fichero (típico de álbumes rippeados). */
    private fun siblingCoverFor(file: File): String? =
        file.parentFile?.listFiles { f ->
            f.isFile &&
                f.nameWithoutExtension.lowercase() in setOf("cover", "folder", "front") &&
                f.extension.lowercase() in setOf("jpg", "jpeg", "png")
        }?.firstOrNull()?.toURI()?.toString()
}

/** Selector de carpeta (Compose Desktop no trae uno nativo) con Swing en el EDT. */
fun chooseMusicFolder(onChosen: (String) -> Unit) {
    SwingUtilities.invokeLater {
        val chooser = JFileChooser(LibraryPreferences.localMusicFolder.ifBlank { null }).apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = "Pick your music folder"
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            onChosen(chooser.selectedFile.absolutePath)
        }
    }
}
