package app.vigroove.android.utils

import java.awt.Desktop
import java.net.URI

/** `LD_LIBRARY_PATH` que había antes de que `packaging/AppRun` pusiera el suyo. Solo existe en el AppImage. */
private const val HOST_LIBRARY_PATH = "VIGROOVE_HOST_LD_LIBRARY_PATH"

/**
 * Abre [url] en el navegador del sistema.
 *
 * **`Desktop.browse` a secas no basta**: dentro del AppImage (y en escritorios sin integración AWT)
 * `isDesktopSupported()` / `isSupported(BROWSE)` devuelven false o lanzan, y el enlace se perdía en
 * silencio — es lo que le pasaba a "Search lyrics online" y a los enlaces de GitHub de Ajustes.
 * Se cae a `xdg-open`, que es lo que usa cualquier escritorio Linux.
 *
 * Dentro del AppImage el orden es el contrario: AWT lanza el navegador con el entorno de la app, y ahí no
 * hay forma de limpiárselo (ver [restoreHostEnvironment]).
 */
fun openInBrowser(url: String) {
    val inAppImage = System.getenv(HOST_LIBRARY_PATH) != null
    if (inAppImage && xdgOpen(url)) return

    val viaAwt = runCatching {
        val desktop = Desktop.getDesktop()
        if (Desktop.isDesktopSupported() && desktop.isSupported(Desktop.Action.BROWSE)) {
            desktop.browse(URI(url))
            true
        } else false
    }.getOrDefault(false)

    if (!viaAwt && !inAppImage) xdgOpen(url)
}

private fun xdgOpen(url: String): Boolean = runCatching {
    ProcessBuilder("xdg-open", url)
        // Nadie lee su salida: sin descartarla, un navegador hablador llenaría el pipe y se quedaría parado.
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .apply { restoreHostEnvironment(environment()) }
        .start()
}.isSuccess

/**
 * Deja el entorno como estaba antes de `AppRun`: con las librerías del AppImage por delante, un programa del
 * sistema carga nuestro gnutls o nuestro ICU en vez de los suyos y puede no arrancar.
 */
internal fun restoreHostEnvironment(environment: MutableMap<String, String>) {
    val original = environment.remove(HOST_LIBRARY_PATH) ?: return
    if (original.isEmpty()) environment.remove("LD_LIBRARY_PATH")
    else environment["LD_LIBRARY_PATH"] = original
    environment.remove("VLC_PLUGIN_PATH")
}
