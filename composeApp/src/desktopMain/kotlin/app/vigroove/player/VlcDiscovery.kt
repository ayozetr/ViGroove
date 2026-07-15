package app.vigroove.player

import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import java.io.File

/**
 * Descubrimiento de libVLC que mira **PRIMERO el que va empaquetado con la app**.
 *
 * **El problema** (verificado en runtime leyendo `/proc/<pid>/maps` del AppImage, no por lectura del
 * código): cargaba `/usr/lib/libvlc.so.5.6.1` — **del sistema** — junto a `libvlccore.so.9` **del bundle**.
 * Una mezcla que aquí cuela solo porque son la misma versión de VLC; con versiones distintas es un choque
 * de ABI. Y en una máquina **sin VLC instalado** no hay `libvlc.so` que encontrar → `AudioPlayerComponent()`
 * lanza `UnsatisfiedLinkError` en el `init` del controlador y **la app muere sin llegar a pintar ventana**.
 *
 * Pasaba porque las estrategias por defecto de vlcj solo miran `/usr/lib*` y `/usr/local/lib*`: **nunca ven
 * el del AppImage**. Y el `LD_LIBRARY_PATH` que exporta `AppRun` no lo salva, porque vlcj hace
 * `NativeLibrary.addSearchPath("vlc", …)` con lo que encuentra y esa ruta explícita **gana** al enlazador.
 *
 * **La solución** usa el mecanismo propio de vlcj en vez de pelearse con él: sus "directory providers" van
 * ordenados por prioridad y `jna.library.path` (**-1**) se consulta ANTES que los directorios del sistema
 * (`WELL_KNOWN_DIRECTORY`, **-3**). Apuntándolo al bundle, las estrategias de siempre encuentran primero el
 * nuestro — sin subclases ni tocar el entorno.
 *
 * Bonus: esto es lo que hará falta en **Windows**, donde no hay `AppRun` (el `.exe` de jpackage no ejecuta
 * ningún script) y **desde Java no se puede hacer `setenv`**, así que el entorno no es una opción.
 */
object VlcDiscovery {
    /** Layouts donde puede estar el libVLC empaquetado, relativos a la raíz de la app. */
    private val LIB_SUBDIRS = listOf(
        "usr/lib", // AppImage (ver packaging/build-appimage.sh)
        "vlc"      // previsto para Windows: <root>\vlc\libvlc.dll
    )

    /**
     * Carpeta del libVLC empaquetado, o `null` si se corre sin empaquetar (Gradle `:composeApp:run`),
     * donde SÍ se quiere el VLC del sistema.
     */
    private val bundledLibDir: File? by lazy {
        val roots = buildList {
            System.getenv("APPDIR")?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
            System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let {
                val launcher = File(it)
                launcher.parentFile?.parentFile?.let(::add) // AppImage/jpackage: <root>/bin/<app>
                launcher.parentFile?.let(::add)             // Windows: <root>\<app>.exe
            }
        }
        roots.asSequence()
            .flatMap { root -> LIB_SUBDIRS.asSequence().map { File(root, it) } }
            .firstOrNull { it.isDirectory }
    }

    /**
     * Descubre libVLC. Devuelve `false` si no encontró ninguno — **quien llama debe mirarlo**: construir el
     * reproductor sin libVLC revienta con `UnsatisfiedLinkError`.
     */
    fun discover(): Boolean {
        bundledLibDir?.let { dir ->
            val existing = System.getProperty("jna.library.path")
            System.setProperty(
                "jna.library.path",
                if (existing.isNullOrBlank()) dir.absolutePath
                else dir.absolutePath + File.pathSeparator + existing
            )
        }
        return NativeDiscovery().discover()
    }
}
