package app.vigroove.player

// Decisiones del reproductor que no dependen de libVLC, aparte para poder probarlas sin audio.

/** Esperas entre reconexiones a una emisora que corta; agotadas, se da por caída. */
private val RADIO_RECONNECT_DELAYS_MS = listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L)

/** Si la emisora aguantó esto antes de cortar, el corte cuenta como nuevo y no como parte de una racha. */
private const val RADIO_STABLE_MS = 60_000L

/** Un tema que "termina" antes de esto no ha sonado: el fichero o el stream vienen vacíos. */
private const val INSTANT_END_MS = 500L

/** Finales instantáneos seguidos que se toleran aunque la cola sea más corta. */
private const val MIN_INSTANT_ENDS = 3

/**
 * Factor de volumen (0..1) del fundido en [positionMs]. Con [durationMs] desconocida (<= 0) solo se aplica
 * la entrada: sin saber dónde acaba el tema no hay salida que atenuar.
 */
internal fun fadeFactor(positionMs: Long, durationMs: Long, windowMs: Long): Float {
    if (windowMs <= 0) return 1f
    val remaining = if (durationMs > 0) durationMs - positionMs else Long.MAX_VALUE
    return when {
        positionMs < windowMs -> positionMs.toFloat() / windowMs
        remaining < windowMs -> remaining.toFloat() / windowMs
        else -> 1f
    }.coerceIn(0f, 1f)
}

/** Reconexiones seguidas que lleva una emisora, contando la que toca ahora, tras sonar [playedMs]. */
internal fun nextRadioAttempt(previousAttempts: Int, playedMs: Long): Int =
    if (playedMs >= RADIO_STABLE_MS) 1 else previousAttempts + 1

/** Espera antes de la reconexión número [attempt] (empezando en 1), o `null` si ya no hay que insistir. */
internal fun radioReconnectDelayMs(attempt: Int): Long? = RADIO_RECONNECT_DELAYS_MS.getOrNull(attempt - 1)

/** Finales instantáneos seguidos tras uno que sonó [playedMs]. */
internal fun nextInstantEnds(previous: Int, playedMs: Long): Int =
    if (playedMs < INSTANT_END_MS) previous + 1 else 0

/**
 * ¿Hay que cortar la repetición? Con un fichero vacío y la repetición puesta, "terminar" lleva a volver a
 * empezar al instante, sin fin. Con la cola en bucle se le da al menos una vuelta entera.
 */
internal fun isEndlessLoop(instantEnds: Int, queueSize: Int): Boolean =
    instantEnds >= maxOf(MIN_INSTANT_ENDS, queueSize)
