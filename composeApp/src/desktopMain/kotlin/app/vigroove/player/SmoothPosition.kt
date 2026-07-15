package app.vigroove.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import kotlin.math.abs

/**
 * Posición de reproducción **interpolada por frames** para que la barra de progreso avance suave (~60 fps)
 * en vez de a saltos de los eventos de VLC (que llegan cada ~250-500 ms). Mientras [isPlaying], avanza sola;
 * se **resincroniza** con [positionMs] en los saltos (seek, cambio de tema o deriva mayor que el umbral),
 * de modo que nunca se aleja de la posición real.
 *
 * La interpolación va **escalada por la velocidad**: la posición del tema corre a `speed` ms por cada ms de
 * reloj. Sin esto, a 0.5× la barra corría al doble de lo real y la resincronización la echaba atrás cada
 * pocas décimas: se veía dar tirones.
 */
@Composable
fun rememberSmoothPosition(positionMs: Long, durationMs: Long, isPlaying: Boolean): Long {
    var smooth by remember { mutableStateOf(positionMs) }
    val speed = app.vigroove.desktop.data.PlayerPreferences.speed

    // Resincroniza con la posición real solo en saltos grandes (seek / cambio de tema / deriva); si el update
    // de VLC coincide con lo interpolado (diferencia pequeña), se deja seguir avanzando sin dar un tirón.
    LaunchedEffect(positionMs) {
        if (abs(positionMs - smooth) > 700) smooth = positionMs
    }

    // Avanza por frames mientras reproduce; al pausar, el efecto se cancela y la posición se congela.
    LaunchedEffect(isPlaying, speed) {
        if (isPlaying) {
            var last = 0L
            while (true) {
                withFrameMillis { frame ->
                    if (last != 0L) {
                        val next = smooth + ((frame - last) * speed).toLong()
                        smooth = if (durationMs > 0) next.coerceAtMost(durationMs) else next
                    }
                    last = frame
                }
            }
        }
    }

    return smooth
}
