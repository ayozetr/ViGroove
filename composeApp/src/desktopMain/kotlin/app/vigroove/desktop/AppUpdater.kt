package app.vigroove.desktop

import app.vigroove.android.utils.restoreHostEnvironment
import app.vigroove.core.data.AppDirs
import app.vigroove.core.data.utils.version
import app.vigroove.providers.github.AppUpdate
import app.vigroove.providers.github.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.system.exitProcess

/** La versión en marcha. La pone Gradle, también en `./gradlew run`. */
val appVersion: String = System.getProperty("vigroove.version") ?: "0.0.0"

/**
 * Actualiza la propia app desde las releases de GitHub. En Linux cambia el AppImage por el nuevo; en Windows
 * abre el instalador, que reconoce la versión anterior y la sustituye.
 */
object AppUpdater {
    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private val appImage: File? = runningAppImage(
        appImage = System.getenv("APPIMAGE"),
        appDir = System.getenv("APPDIR"),
        javaHome = System.getProperty("java.home")
    )

    /** Lo pone jpackage: sin él se está ejecutando desde el código, y no hay instalación que actualizar. */
    private val isInstalledOnWindows = isWindows && System.getProperty("jpackage.app-version") != null

    /** `false` si no hay nada que sustituir, o no se puede escribir donde está: queda enseñar la descarga. */
    val canInstall = isInstalledOnWindows || appImage?.absoluteFile?.parentFile?.canWrite() == true

    val updater = Updater(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        isNewer = { it.version > appVersion.version },
        matches = { it.endsWith(if (isWindows) ".exe" else "-x86_64.AppImage") },
        destination = ::destination,
        install = ::install
    )

    // Junto al AppImage, y no en una carpeta temporal: el cambio solo es atómico dentro del mismo disco.
    private fun destination(update: AppUpdate) =
        appImage?.let { File(it.path + ".update") } ?: File(AppDirs.data, "updates/${File(update.asset.name).name}")

    private suspend fun install(file: File) = withContext(Dispatchers.IO) {
        if (isWindows) {
            ProcessBuilder(file.path).start()
            // El instalador no puede cambiar ficheros en uso.
            exitProcess(0)
        }

        val target = checkNotNull(appImage) { "Not running from an AppImage" }
        check(file.setExecutable(true)) { "Couldn't make the update executable" }
        Files.move(
            file.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
        Unit
    }

    /**
     * Cierra la app y abre la versión nueva. Espera a que esta termine: con las dos a la vez, la nueva vería la
     * instancia abierta y se iría (ver [SingleInstance]).
     */
    fun restart() {
        val target = appImage ?: return
        ProcessBuilder(
            "sh",
            "-c",
            "while kill -0 \"$1\" 2>/dev/null; do sleep 0.2; done; exec \"$2\"",
            "sh",
            ProcessHandle.current().pid().toString(),
            target.path
        )
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .apply { restoreHostEnvironment(environment()) }
            .start()
        exitProcess(0)
    }
}

/**
 * El AppImage desde el que corre **esta** app, o `null`.
 *
 * `APPIMAGE` a secas no vale: se hereda, así que lanzando ViGroove desde un terminal que también es un AppImage
 * apuntaría al terminal, y la actualización lo machacaría. Es el nuestro solo si nuestra JVM está dentro.
 */
internal fun runningAppImage(appImage: String?, appDir: String?, javaHome: String?): File? {
    if (appImage.isNullOrBlank() || appDir.isNullOrBlank() || javaHome == null) return null
    if (!File(javaHome).startsWith(File(appDir))) return null

    return File(appImage).takeIf { it.isFile }
}
