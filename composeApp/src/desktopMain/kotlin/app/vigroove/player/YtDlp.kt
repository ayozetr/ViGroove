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
    /** En Windows `ProcessBuilder` resuelve por `PATHEXT`: hace falta el `.exe`, el binario Linux no vale. */
    private val binaryName =
        if (System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)) "yt-dlp.exe"
        else "yt-dlp"

    val path: String by lazy { findBundled()?.absolutePath ?: findOnPath()?.absolutePath ?: binaryName }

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
            .map { File(it, binaryName) }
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
