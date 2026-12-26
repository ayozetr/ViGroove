package app.vigroove.providers.piped

import io.ktor.http.Url

/** Equipos de la propia red, donde un `http://` a secas es lo normal en una instancia casera. */
private val localHost = Regex(
    """(127|10|192\.168|172\.(1[6-9]|2\d|3[01]))\.[\d.]+|[^.]+(\.(local|lan))?""",
    RegexOption.IGNORE_CASE
)

/**
 * La instancia que ha escrito el usuario, siempre con esquema.
 *
 * `Url("piped.example.com")` **no falla**: lo toma por una ruta relativa y el host sale `localhost`, así que
 * no vale probar primero sin esquema y luego con él. Un `http://` hacia internet se sube a HTTPS: por ahí
 * van el usuario y la contraseña.
 *
 * `null` si no hay forma de sacar un host de lo escrito.
 */
fun pipedInstanceUrl(input: String): Url? {
    val address = input.trim()
    val scheme = address.substringBefore("://", missingDelimiterValue = "").lowercase()
    val rest = address.substringAfter("://").trimEnd('/')
    val host = rest.substringBefore('/').substringBefore(':')
    if (host.isEmpty() || host.any { it.isWhitespace() }) return null

    val secure = scheme != "http" || !localHost.matches(host)
    return runCatching { Url("${if (secure) "https" else "http"}://$rest") }.getOrNull()
}
