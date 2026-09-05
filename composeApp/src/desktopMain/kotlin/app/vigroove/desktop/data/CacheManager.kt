package app.vigroove.desktop.data

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import okio.Path.Companion.toPath
import java.io.File
import app.vigroove.core.data.AppDirs

/**
 * Gestión de la caché de la app en escritorio: **portadas** (disk cache de Coil, en ruta conocida) y
 * **letras** (filas de la tabla `Lyrics` en Room). Permite medir el tamaño y borrarlo todo desde Ajustes.
 * Las descargas explícitas del usuario (`~/.local/share/ViGroove/downloads`) NO son caché y no se tocan.
 */
object CacheManager {
    /**
     * Carpeta del disk cache de imágenes, en ruta conocida para poder medir/borrar.
     *
     * Vive en `$XDG_CACHE_HOME` y no en la de datos: son 512 MB regenerables que no pintan nada en un
     * backup. `migrateFromData` se lleva la carpeta de la ubicación antigua la primera vez, para no
     * obligar a redescargar las portadas que el usuario ya tiene.
     */
    val imageCacheDir: File by lazy { AppDirs.migrateFromData("image_cache") }

    /** Carátulas incrustadas de ficheros locales, extraídas por LocalLibrary. También es caché (se re-extrae). */
    private val localCoversDir: File by lazy { AppDirs.migrateFromData("local_covers") }

    /**
     * Configura el `ImageLoader` singleton de Coil con un disk cache en [imageCacheDir] (máx. 512 MB).
     * Debe llamarse al arrancar, ANTES de mostrar cualquier imagen.
     */
    fun configureImageLoader() {
        runCatching {
            SingletonImageLoader.setSafe { context ->
                ImageLoader.Builder(context)
                    .diskCache {
                        DiskCache.Builder()
                            .directory(imageCacheDir.absolutePath.toPath())
                            .maxSizeBytes(512L * 1024 * 1024)
                            .build()
                    }
                    .build()
            }
        }
    }

    /** Bytes que ocupa la caché de portadas ahora mismo (disk cache de Coil + carátulas locales extraídas). */
    fun sizeBytes(): Long {
        val coil = runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE).diskCache?.size }.getOrNull()
            ?: dirSize(imageCacheDir)
        return coil + dirSize(localCoversDir)
    }

    /** Borra TODA la caché: portadas (disk cache + carátulas locales) + letras (tabla `Lyrics`). No toca las descargas. */
    fun clear() {
        val diskCache = runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE).diskCache }.getOrNull()
        if (diskCache != null) runCatching { diskCache.clear() }
        else runCatching { imageCacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        // local_covers crecía sin límite y no lo borraba nadie (los `.img` de ficheros que cambian de tamaño
        // quedaban huérfanos). Se limpia aquí; LocalLibrary los re-extrae al reescanear si hacen falta.
        runCatching { localCoversDir.listFiles()?.forEach { it.delete() } }
        Database.clearLyrics()
    }

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
