package app.vigroove.core.data.utils

/**
 * Factor de volumen (0..1) del fundido en [positionMs]. Con [durationMs] desconocida (<= 0) solo se aplica
 * la entrada: sin saber dónde acaba el tema no hay salida que atenuar.
 */
fun fadeFactor(positionMs: Long, durationMs: Long, windowMs: Long): Float {
    if (windowMs <= 0) return 1f
    val remaining = if (durationMs > 0) durationMs - positionMs else Long.MAX_VALUE
    return when {
        positionMs < windowMs -> positionMs.toFloat() / windowMs
        remaining < windowMs -> remaining.toFloat() / windowMs
        else -> 1f
    }.coerceIn(0f, 1f)
}
