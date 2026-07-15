package app.vigroove.android.utils

import java.awt.Desktop
import java.net.URI

/**
 * Abre [url] en el navegador del sistema.
 *
 * **`Desktop.browse` a secas no basta**: dentro del AppImage (y en escritorios sin integración AWT)
 * `isDesktopSupported()` / `isSupported(BROWSE)` devuelven false o lanzan, y el enlace se perdía en
 * silencio — es lo que le pasaba a "Search lyrics online" y a los enlaces de GitHub de Ajustes.
 * Se cae a `xdg-open`, que es lo que usa cualquier escritorio Linux.
 */
fun openInBrowser(url: String) {
    val viaAwt = runCatching {
        val desktop = Desktop.getDesktop()
        if (Desktop.isDesktopSupported() && desktop.isSupported(Desktop.Action.BROWSE)) {
            desktop.browse(URI(url))
            true
        } else false
    }.getOrDefault(false)

    if (!viaAwt) runCatching { ProcessBuilder("xdg-open", url).start() }
}
