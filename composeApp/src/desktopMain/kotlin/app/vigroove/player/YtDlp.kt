package app.vigroove.player

import java.io.File

/**
 * Localiza el binario de **yt-dlp**, del que depende TODO (resolver el stream y descargar).
 *
 * Antes se invocaba como `ProcessBuilder("yt-dlp", …)`, fiándose del `PATH`. Eso solo funciona dentro del
 * AppImage **porque `packaging/AppRun` le inyecta el PATH** antes de arrancar la app; con el `.deb`, con
 * `:composeApp:run` o con cualquier otro empaquetado se caía al del sistema… o a ninguno, y entonces no
 * sonaba nada (con un "Couldn't load this track" que no dice de qué va).
 *
 * Y hacia Windows es un bloqueante: el `.exe` de jpackage **no ejecuta ningún script**, así que allí no hay
 * dónde enganchar el PATH. Por eso se resuelve por ruta absoluta a partir del propio ejecutable.
 *
 * Orden: junto a la app (empaquetado) → `PATH` (instalado por el usuario) → el nombre pelado, para que el
 * mensaje de error del SO sea el que toca si no está en ningún sitio.
 */
object YtDlp {
    private val isWindows =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    /**
     * Nombres a probar junto al ejecutable, en orden.
     *
     * En Windows son **dos**, y el `.cmd` importa: el bundle no trae un `yt-dlp.exe`, sino el **zipapp**
     * (3 MB) sobre un Python embebido, con un `.cmd` de una línea que los une — igual que el wrapper de
     * shell del AppImage. El binario oficial `.exe` es un PyInstaller de 39 MB que además no comprime.
     *
     * Antes aquí solo estaba `yt-dlp.exe`, así que el bundle de Windows **nunca se encontraba**: la app caía
     * al PATH, no había nada, y cada reproducción moría con "playback error" sin más pista. Comprobado que
     * `ProcessBuilder` ejecuta un `.cmd` por ruta absoluta y que `canExecute()` lo da por bueno.
     */
    private val binaryNames =
        if (isWindows) listOf("yt-dlp.exe", "yt-dlp.cmd") else listOf("yt-dlp")

    /** Para el respaldo por `PATH`, donde sí manda `PATHEXT`. */
    private val binaryName = binaryNames.first()

    val path: String by lazy { findBundled()?.absolutePath ?: findOnPath()?.absolutePath ?: binaryName }

    /** El Python del paquete. Sin él, el del sistema, que tendrá su propio yt-dlp. */
    val python: String by lazy { bundled("bin/python3.13", "python/python.exe")?.absolutePath ?: "python3" }

    /** El yt-dlp del paquete, tal como lo importa Python. */
    val zipapp: File? by lazy { bundled("yt-dlp", "yt-dlp.pyz") }

    /** Resuelve el reto de JavaScript de YouTube. */
    val quickJs: File? by lazy { bundled("bin/qjs", "python/qjs.exe") }

    /** Un archivo que va junto al yt-dlp del paquete. */
    private fun bundled(linux: String, windows: String): File? {
        val folder = findBundled()?.parentFile ?: return null
        val file = if (isWindows) File(folder, windows) else File(folder.parentFile, "lib/python/$linux")
        return file.takeIf { it.isFile }
    }

    /**
     * Busca junto al ejecutable. `jpackage.app-path` lo pone jpackage (apunta al lanzador); `APPDIR`, el
     * runtime de AppImage. Se prueban las rutas típicas de cada empaquetado.
     */
    private fun findBundled(): File? {
        val roots = buildList {
            // AppImage: el runtime exporta APPDIR, y el script deja el binario en <AppDir>/usr/bin.
            System.getenv("APPDIR")?.takeIf { it.isNotBlank() }?.let { add(File(it, "usr/bin")) }

            System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let {
                val launcher = File(it)          // AppImage: <AppDir>/bin/ViGroove · Windows: …\ViGroove.exe
                val appRoot = launcher.parentFile?.parentFile
                add(File(appRoot, "usr/bin"))    // AppImage sin APPDIR (respaldo del anterior)
                add(launcher.parentFile)         // Windows: junto al .exe
                add(File(appRoot, "lib/app"))    // jpackage en Linux/macOS
            }
        }
        return roots.asSequence()
            .filterNotNull()
            .flatMap { dir -> binaryNames.asSequence().map { File(dir, it) } }
            .firstOrNull { it.isFile && it.canExecute() }
    }

    private fun findOnPath(): File? =
        System.getenv("PATH").orEmpty()
            .split(File.pathSeparatorChar)
            .asSequence()
            .filter { it.isNotBlank() }
            .map { File(it, binaryName) }
            .firstOrNull { it.isFile && it.canExecute() }
}

/**
 * Mata el proceso **y sus hijos**. En Windows yt-dlp es un `.cmd`: matar solo el proceso lanzado se lleva a
 * `cmd.exe` y deja vivo el `python.exe` que hace el trabajo, con el fichero de la descarga abierto.
 */
internal fun Process.killTree() {
    runCatching { descendants().forEach { it.destroyForcibly() } }
    destroyForcibly()
}
