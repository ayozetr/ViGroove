package app.vigroove.providers.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class Thumbnail(
    val url: String,
    val height: Int?,
    val width: Int?
) {
    /**
     * `yt3.googleusercontent.com` es el host que usa YouTube Music para las portadas de hoy y faltaba:
     * sin él la URL salía intacta y se usaba a los 60×60 con que viene de la API.
     */
    fun size(size: Int) = when {
        url.startsWith("https://lh3.googleusercontent.com") -> "$url-w$size-h$size"
        url.startsWith("https://yt3.googleusercontent.com") -> "$url-w$size-h$size"
        url.startsWith("https://yt3.ggpht.com") -> "$url-s$size"
        else -> url
    }
}
