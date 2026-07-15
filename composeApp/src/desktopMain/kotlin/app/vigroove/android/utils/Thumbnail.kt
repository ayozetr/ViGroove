package app.vigroove.android.utils

// Portado de utils/Utils.kt (solo la parte de thumbnail). En desktop el tamaño máximo
// es una constante en vez de una preferencia (AppearancePreferences es Android-only por ahora).
private const val MAX_THUMBNAIL_SIZE = 1920

/**
 * Pide una miniatura de YouTube a [size] píxeles reescribiendo su URL.
 *
 * **`yt3.googleusercontent.com` es el host que usa YouTube Music para las portadas de HOY** y faltaba
 * (solo estaban `lh3.googleusercontent` y `yt3.ggpht`, que también trae el original). Como no casaba, la
 * URL salía intacta y se usaba tal cual venía de la API: **`=w60-h60`, 60×60 píxeles**. De ahí venían
 * las portadas borrosas del mosaico Y que el reproductor acabara pidiéndole a Deezer una portada
 * "en alta" — que a veces es de OTRA edición del disco. Verificado: la misma URL a `-w1200-h1200`
 * devuelve 1200×1200 (285 KB frente a 4 KB).
 *
 * Nota: Google se queda con el ÚLTIMO `-w/-h` de la URL, así que concatenar sobre un `=w60-h60` previo
 * funciona (verificado); no hace falta reescribir el sufijo existente.
 */
fun String?.thumbnail(
    size: Int,
    maxSize: Int = MAX_THUMBNAIL_SIZE
): String? {
    val actualSize = size.coerceAtMost(maxSize)
    return when {
        this?.startsWith("https://lh3.googleusercontent.com") == true -> "$this-w$actualSize-h$actualSize"
        this?.startsWith("https://yt3.googleusercontent.com") == true -> "$this-w$actualSize-h$actualSize"
        this?.startsWith("https://yt3.ggpht.com") == true -> "$this-w$actualSize-h$actualSize-s$actualSize"
        else -> this
    }
}
