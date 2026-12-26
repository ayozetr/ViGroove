@file:OptIn(UnstableApi::class)

package app.vigroove.android.service

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.CleartextNotPermittedException
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import app.vigroove.android.utils.findCause
import app.vigroove.core.data.RADIO_KEY_PREFIX
import app.vigroove.core.data.isRadio
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

// Las decisiones del reproductor que no necesitan ni el reproductor ni Android para tomarse.

private val RECOVERY_DELAYS = longArrayOf(1_000L, 5_000L, 15_000L, 30_000L)

private const val MIN_SPONSORBLOCK_WAIT = 20L
private const val MAX_SPONSORBLOCK_WAIT = 1_000L

private const val LOCAL_AUDIO_URI = "content://media/external/audio/media/"

/** Lado de las portadas de las listas del coche. */
internal const val AUTO_COVER_SIZE = 512

/** Lo que se espera tras crear el servicio para preparar yt-dlp. */
internal const val WARM_UP_DELAY = 1_500L

/** Ventaja de la consulta a YouTube sobre yt-dlp. */
internal const val RESOLVE_HEAD_START = 300L

/**
 * Hace [first] y [second] a la vez y devuelve los dos resultados. [second] no se puede cancelar una vez en marcha,
 * así que sale cuando acaba [first] o pasan [headStart] ms: al saltar canciones deprisa no llega a empezar.
 */
internal suspend fun <A, B> overlapping(
    headStart: Long,
    first: suspend () -> A,
    second: suspend () -> B
): Pair<A, B> = coroutineScope {
    val pending = async { first() }
    withTimeoutOrNull(headStart) { pending.join() }
    val result = second()

    pending.await() to result
}

/** Espera antes del reintento número [attempt] (desde 0), o `null` cuando ya no tiene sentido insistir. */
internal fun recoveryDelayMillis(attempt: Int): Long? = RECOVERY_DELAYS.getOrNull(attempt)

/** ¿Es un corte que se puede arreglar solo (cobertura, servidor saturado) y no un fallo de la canción? */
internal fun Throwable.isConnectionError(): Boolean {
    findCause<InvalidResponseCodeException>()?.let { return it.responseCode == 416 || it.responseCode >= 500 }
    if (findCause<CleartextNotPermittedException>() != null) return false

    return findCause<HttpDataSourceException>() != null ||
        findCause<UnreachableSourceException>() != null ||
        findCause<UnknownHostException>() != null ||
        findCause<SocketException>() != null ||
        findCause<SocketTimeoutException>() != null
}

/**
 * La URI que se reproduce para un id guardado. En la cola persistente solo queda el id, y para un fichero local
 * o una emisora el id **no** es una dirección que el reproductor entienda.
 */
internal fun playableUri(mediaId: String): String = when {
    mediaId.startsWith(LOCAL_KEY_PREFIX) -> LOCAL_AUDIO_URI + mediaId.removePrefix(LOCAL_KEY_PREFIX)
    mediaId.isRadio() -> mediaId.removePrefix(RADIO_KEY_PREFIX)
    else -> mediaId
}

/** Primer índice permitido después de [current], dando la vuelta a la cola como mucho una vez. */
internal fun nextAllowedIndex(count: Int, current: Int, isAllowed: (Int) -> Boolean): Int? =
    (1 until count).map { (current + it) % count }.firstOrNull(isAllowed)

/**
 * Bytes que quedan hasta el final si son menos que un trozo entero, o `null` si no se está en la cola del
 * fichero. Ahí nunca hay un trozo completo en caché, por mucho que la canción esté descargada.
 */
internal fun tailLength(position: Long, chunkLength: Long, contentLength: Long?): Long? =
    contentLength?.minus(position)?.takeIf { it in 1 until chunkLength }

internal sealed interface SponsorBlockStep {
    data class Wait(val millis: Long) : SponsorBlockStep
    data class SkipTo(val position: Long) : SponsorBlockStep
}

/** Qué hacer en [position] con los tramos a saltar, ordenados por inicio. Siempre espera algo o salta. */
internal fun sponsorBlockStep(segments: List<LongRange>, position: Long, speed: Float): SponsorBlockStep {
    // Tras el último tramo se sigue mirando, sin prisa: se puede volver atrás.
    val next = segments.firstOrNull { position < it.last } ?: return SponsorBlockStep.Wait(MAX_SPONSORBLOCK_WAIT)
    if (position >= next.first) return SponsorBlockStep.SkipTo(next.last)

    return SponsorBlockStep.Wait(
        ((next.first - position) / speed.coerceAtLeast(0.01f))
            .toLong()
            .coerceIn(MIN_SPONSORBLOCK_WAIT, MAX_SPONSORBLOCK_WAIT)
    )
}

/** Deja pasar un reintento cada [intervalMillis] tras un fallo, para no repetir en bucle lo que no carga. */
internal class RetryGate(private val intervalMillis: Long) {
    private var failedAt: Long? = null

    fun onFailure(now: Long) {
        failedAt = now
    }

    fun reset() {
        failedAt = null
    }

    fun shouldRetry(now: Long) = failedAt?.let { now - it >= intervalMillis } == true
}
