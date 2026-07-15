package app.vigroove.core.data

import java.io.File

/**
 * Carpetas de la app en escritorio. **Único sitio donde se decide dónde vive cada cosa.**
 *
 * Antes esto era el mismo copy-paste repartido por 7 sitios de 3 módulos, con 4 variantes sutilmente
 * distintas (una sin `takeIf`, otra sin respaldo a `HOME`…). Lo grave: la ruta de la BD estaba
 * **DUPLICADA** entre quien la abre (`core:database`) y el backup/restore de Ajustes, así que cambiar una
 * y olvidar la otra habría hecho que el backup escribiera en un fichero distinto **en silencio**.
 *
 * **Windows**: `%APPDATA%` en vez de XDG. Ojo, esto no era "código roto que no compila": Java normaliza
 * `/` a `\` y `getenv("HOME")` es null en Windows (cae bien a `user.home`), así que la app arrancaba —
 * pero creaba `C:\Users\<user>\.local\share\ViGroove`, que no es sitio para nada en Windows.
 *
 * Las rutas de Linux se mantienen EXACTAMENTE como estaban: esto unifica, no reubica (mover la caché o la
 * BD dejaría huérfanos los datos que ya tiene el usuario).
 */
object AppDirs {
    private const val APP = "ViGroove"

    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private val home: String
        get() = System.getenv("HOME")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")

    /** Datos del usuario: BD, descargas, cola, portadas locales, caché de imágenes. */
    val data: File by lazy { resolve(xdgVar = "XDG_DATA_HOME", xdgFallback = ".local/share") }

    /** Configuración: los `.properties` de preferencias. */
    val config: File by lazy { resolve(xdgVar = "XDG_CONFIG_HOME", xdgFallback = ".config") }

    private fun resolve(xdgVar: String, xdgFallback: String): File {
        val base = if (isWindows) {
            System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: home
        } else {
            System.getenv(xdgVar)?.takeIf { it.isNotBlank() } ?: "$home/$xdgFallback"
        }
        return File(base, APP).apply { mkdirs() }
    }
}
