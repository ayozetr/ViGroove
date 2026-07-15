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
    /** Carpeta del disk cache de imágenes, en ruta conocida para poder medir/borrar. */
    val imageCacheDir: File by lazy {
        File(AppDirs.data, "image_cache").apply { mkdirs() }
    }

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

    /** Bytes que ocupa la caché de portadas ahora mismo. */
    fun sizeBytes(): Long =
        runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE).diskCache?.size }.getOrNull()
            ?: dirSize(imageCacheDir)

    /** Borra TODA la caché: portadas (disk cache) + letras (tabla `Lyrics`). No toca las descargas. */
    fun clear() {
        val diskCache = runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE).diskCache }.getOrNull()
        if (diskCache != null) runCatching { diskCache.clear() }
        else runCatching { imageCacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        Database.clearLyrics()
    }

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
