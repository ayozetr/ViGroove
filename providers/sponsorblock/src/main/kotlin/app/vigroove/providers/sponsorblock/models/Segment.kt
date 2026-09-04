package app.vigroove.providers.sponsorblock.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.seconds

@Serializable
data class Segment(
    internal val segment: List<Double>,
    @SerialName("UUID")
    val uuid: String? = null,
    val category: Category,
    @SerialName("actionType")
    val action: Action,
    val description: String
) {
    // getOrNull, no first()/[1]: un `segment` con <2 elementos (dato del servidor) lanzaba y escapaba del
    // Result.map, matando la corrutina de SponsorBlock del tema. Con fallback a 0.0 = tramo vacío (sin salto).
    val start get() = (segment.getOrNull(0) ?: 0.0).seconds
    val end get() = (segment.getOrNull(1) ?: 0.0).seconds
}
