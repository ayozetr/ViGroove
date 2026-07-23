package app.vigroove.providers.sponsorblock.requests

import app.vigroove.providers.sponsorblock.SponsorBlock
import app.vigroove.providers.sponsorblock.models.Action
import app.vigroove.providers.sponsorblock.models.Category
import app.vigroove.providers.sponsorblock.models.Segment
import app.vigroove.providers.utils.SerializableUUID
import app.vigroove.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Igual que [segments], pero **sin decirle al servidor qué vídeo escuchas**.
 *
 * En vez de mandar el `videoID`, manda solo el **prefijo (4 chars) del sha256** del id. El servidor
 * devuelve TODOS los vídeos cuyo hash empieza por ese prefijo y el filtrado final se hace **aquí**, así
 * sponsor.ajay.app no puede reconstruir tu historial de escucha. Es lo que ya hacía el reproductor de
 * escritorio; esto lo lleva también a Android, que hasta ahora mandaba el id en claro con [segments].
 *
 * 4 es el mínimo que acepta la API y el que más anonimato da: más caracteres = menos candidatos = más
 * fácil deducir cuál era el tuyo. Mismo tipo de retorno que [segments] para que sea un cambio de una línea
 * en quien lo llame.
 */
suspend fun SponsorBlock.segmentsByHash(
    videoId: String,
    categories: List<Category>? = listOf(Category.Sponsor, Category.OfftopicMusic, Category.PoiHighlight),
    actions: List<Action>? = listOf(Action.Skip, Action.POI),
    segments: List<SerializableUUID>? = null
) = runCatchingCancellable {
    httpClient.get("/api/skipSegments/${sha256Prefix(videoId)}") {
        if (!categories.isNullOrEmpty()) categories.forEach { parameter("category", it.serialName) }
        // El endpoint por hash filtra la acción con `actionType` (no `action` como el de videoID).
        if (!actions.isNullOrEmpty()) actions.forEach { parameter("actionType", it.serialName) }
        if (!segments.isNullOrEmpty()) segments.forEach { parameter("requiredSegment", it) }
        parameter("service", "YouTube")
    }.body<List<HashedVideo>>()
        // La respuesta trae vídeos de OTROS ids con el mismo prefijo: quedarse SOLO con el pedido, si no
        // se mezclarían tramos de canciones ajenas y se saltarían trozos al azar.
        .firstOrNull { it.videoID == videoId }
        ?.segments
        .orEmpty()
}

/** Envoltorio del endpoint por hash: `[{ videoID, hash, segments:[…] }]`, uno por vídeo del prefijo. */
@Serializable
private data class HashedVideo(
    val videoID: String,
    val segments: List<Segment>
)

private const val HASH_PREFIX_LENGTH = 4

// `and 0xFF` es necesario: un Byte negativo (0x80..0xFF) formateado directamente con "%02x" sale con
// extensión de signo ("ffffff80") y desplazaría el prefijo. Con la máscara sale el hex correcto.
private fun sha256Prefix(videoId: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(videoId.toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        .take(HASH_PREFIX_LENGTH)
