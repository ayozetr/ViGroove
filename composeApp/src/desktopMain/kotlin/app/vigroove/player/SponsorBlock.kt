package app.vigroove.player

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest

/**
 * **SponsorBlock** para música: consulta a la API colaborativa de sponsor.ajay.app los tramos marcados como
 * `music_offtopic` (intros/outros no musicales, aplausos, silencios) y los devuelve en milisegundos para que
 * el reproductor los **salte**.
 *
 * ## Privacidad: se usa el endpoint POR HASH, no el que manda el id
 *
 * La API tiene dos formas. La directa (`?videoID=<id>`) **le cuenta al servidor exactamente qué estás
 * escuchando, tema a tema** — o sea, le va regalando tu historial. Esta app usaba esa, y activada por
 * defecto: era la peor fuga del port.
 *
 * Aquí se usa la que existe justo para evitarlo: se mandan **solo los 4 primeros caracteres del sha256** del
 * id. El servidor devuelve TODOS los vídeos que empiezan por ese prefijo y **el filtrado se hace aquí**.
 * Verificado contra la API real: un prefijo devolvió 4 vídeos candidatos → el servidor no puede saber cuál
 * de ellos escuchas (y a menudo ninguno de los devueltos es el tuyo).
 *
 * **Ojo al tocar el parseo**: la respuesta trae segmentos de OTROS vídeos. Hay que quedarse solo con la
 * entrada cuyo `videoID` coincide; buscar `"segment":[…]` por todo el cuerpo (como hacía la versión con el
 * regex) mezclaría tramos de canciones ajenas y saltaría trozos al azar.
 *
 * Tolerante: si la API falla o el tema no tiene tramos, devuelve lista vacía.
 */
object SponsorBlock {
    data class Segment(val startMs: Long, val endMs: Long)

    private val http = HttpClient.newBuilder()
        .connectTimeout(java.time.Duration.ofSeconds(5))
        .build()
    // Acotada: ver `lruCache`. Antes crecía sin tope durante toda la sesión.
    private val cache = lruCache<String, List<Segment>>(maxSize = 500)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Longitud del prefijo de hash. La API acepta 4..32; **4 es el mínimo, y el que más anonimato da**: más
     * caracteres = menos candidatos = más fácil deducir cuál era el tuyo.
     */
    private const val HASH_PREFIX_LENGTH = 4

    /** Segmentos a saltar de [videoId] (en ms). Llamada BLOQUEANTE: usar desde `Dispatchers.IO`. */
    fun segmentsFor(videoId: String): List<Segment> {
        cache[videoId]?.let { return it }

        val segments = runCatching {
            val prefix = sha256Hex(videoId).take(HASH_PREFIX_LENGTH)
            val req = HttpRequest.newBuilder()
                .uri(
                    URI.create(
                        "https://sponsor.ajay.app/api/skipSegments/$prefix" +
                            "?category=music_offtopic&actionType=skip"
                    )
                )
                .timeout(java.time.Duration.ofSeconds(5))
                .header("User-Agent", "ViGroove")
                .GET()
                .build()
            val resp = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() !in 200..299) return@runCatching null

            parseForVideo(resp.body(), videoId)
        }.getOrNull()

        // Solo se cachea si la respuesta se parseó bien (aunque sea lista vacía = "sin tramos"). Un fallo
        // transitorio / no-2xx devuelve null y NO se cachea, para reintentar en la próxima reproducción.
        if (segments == null) return emptyList()
        cache[videoId] = segments
        return segments
    }

    /** Se queda SOLO con los tramos del vídeo pedido: la respuesta trae también los de otros del prefijo. */
    private fun parseForVideo(body: String, videoId: String): List<Segment> {
        val root = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        val entry = root.firstOrNull { element ->
            runCatching { element.jsonObject["videoID"]?.jsonPrimitive?.content }.getOrNull() == videoId
        } ?: return emptyList()

        val segments = runCatching { entry.jsonObject["segments"]?.jsonArray }.getOrNull() ?: return emptyList()
        return segments.mapNotNull { seg ->
            val pair = runCatching { seg.jsonObject["segment"]?.jsonArray }.getOrNull() ?: return@mapNotNull null
            val start = runCatching { pair[0].jsonPrimitive.content.toDouble() }.getOrNull() ?: return@mapNotNull null
            val end = runCatching { pair[1].jsonPrimitive.content.toDouble() }.getOrNull() ?: return@mapNotNull null
            if (end > start) Segment((start * 1000).toLong(), (end * 1000).toLong()) else null
        }.sortedBy { it.startMs }
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
