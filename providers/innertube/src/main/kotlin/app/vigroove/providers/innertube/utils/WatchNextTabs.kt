package app.vigroove.providers.innertube.utils

import app.vigroove.providers.innertube.models.NextResponse

/**
 * Prefijo del `browseId` de la pestaña **Related** ("Te podría gustar", "Discos similares"…).
 *
 * Los `browseId` de YouTube Music llevan el tipo delante: `MPTR…` es el contenido relacionado con un tema
 * y `MPLY…` su letra. Ese prefijo es lo estable; la posición de la pestaña no.
 */
const val BROWSE_ID_RELATED = "MPTR"

/** Prefijo del `browseId` de la pestaña **Lyrics**. Ver [BROWSE_ID_RELATED]. */
const val BROWSE_ID_LYRICS = "MPLY"

/**
 * Saca de una respuesta de `/next` el `browseId` de una de sus pestañas, **buscándola por su tipo**.
 *
 * Antes se cogía por posición, y eso se rompió solo: YouTube añadió una pestaña de comentarios y las
 * "Selecciones rápidas" dejaron de cargar en el móvil y en el escritorio. Comprobado contra la API el
 * 2026-09-05, la respuesta trae ahora cuatro pestañas:
 *
 * ```
 * [0] Up next   (sin browseId)
 * [1] Lyrics    MPLY…
 * [2] Comments  (sin browseId)   <- aquí se miraba antes buscando Related
 * [3] Related   MPTR…
 * ```
 *
 * O sea que el índice 2 pasó de ser Related a ser una pestaña sin `browseId` ninguno: la petición se
 * quedaba en nada y la pantalla, en el esqueleto de carga.
 *
 * Se busca por prefijo y no por título porque el título viene traducido al idioma de la petición.
 * [fallbackIndex] queda como red por si algún día cambian también los prefijos.
 */
internal fun NextResponse.watchNextBrowseId(prefix: String, fallbackIndex: Int): String? {
    val tabs = contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs
        ?: return null

    return tabs
        .firstNotNullOfOrNull { tab ->
            tab.tabRenderer?.endpoint?.browseEndpoint?.browseId?.takeIf { it.startsWith(prefix) }
        }
        ?: tabs.getOrNull(fallbackIndex)?.tabRenderer?.endpoint?.browseEndpoint?.browseId
}
