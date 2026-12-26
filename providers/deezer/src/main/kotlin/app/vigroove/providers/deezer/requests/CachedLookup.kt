package app.vigroove.providers.deezer.requests

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import java.io.IOException

/**
 * Error de la API de Deezer. Lo manda con **HTTP 200** (la cuota agotada, sobre todo), así que
 * `expectSuccess` no lo ve y la respuesta parece una búsqueda sin resultados.
 */
@Serializable
internal data class DeezerError(val message: String? = null, val code: Int? = null)

internal fun DeezerError?.throwIfPresent() {
    if (this != null) throw IOException("Deezer error $code: $message")
}

/**
 * Lo que haya en la caché para [key] o, si no, lo que devuelva [block], que se guarda.
 *
 * Un "no hay nada" también se guarda (como `""`), pero **solo si la petición terminó bien**. Un corte de red,
 * la cuota o una cancelación no dicen nada del tema: guardarlos lo dejaba sin carátula hasta reiniciar, y
 * pasaba con solo saltar canciones deprisa.
 */
internal inline fun MutableMap<String, String>.cachedLookup(key: String, block: () -> String?): String? {
    this[key]?.let { return it.ifEmpty { null } }

    val result = runCatching(block)
    result.exceptionOrNull()?.let { if (it is CancellationException) throw it else return null }

    val value = result.getOrNull()
    this[key] = value.orEmpty()
    return value
}
