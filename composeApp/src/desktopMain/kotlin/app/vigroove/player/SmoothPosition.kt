package app.vigroove.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
    // El MISMO acotado que aplica el reproductor (`VlcjPlayerController.setSpeed`). La preferencia guarda el
    // valor CRUDO —el slider llega a 0 y enseña "velocidad mínima", que es del diseño del original— pero
    // libVLC recibe 0.01. Sin acotar aquí, con la velocidad a 0 el audio avanzaba (a 0.01×) y la barra no:
    // se quedaba clavada hasta acumular los 700 ms de deriva que exige la resincronización, ~70 segundos.
    val speed = app.vigroove.desktop.data.PlayerPreferences.speed.coerceAtLeast(0.01f)

    // Resincroniza con la posición real solo en saltos grandes (seek / cambio de tema / deriva); si el update
    // de VLC coincide con lo interpolado (diferencia pequeña), se deja seguir avanzando sin dar un tirón.
    LaunchedEffect(positionMs) {
        if (abs(positionMs - smooth) > 700) smooth = positionMs
    }

    // `rememberUpdatedState` y NO una clave más del efecto: el bucle tiene que ver la duración al día, pero
    // meterla en las claves reiniciaría la interpolación en cada `lengthChanged` y daría un tirón.
    //
    // Hace falta porque el bloque de un `LaunchedEffect` captura los valores de SU composición: al cambiar de
    // tema, `_isPlaying` ya está en `true` y un `MutableStateFlow` **no reemite un valor igual**, así que el
    // efecto no se reinicia y se quedaba con la duración del tema anterior. Con una pista más larga que
    // aquella, el `coerceAtMost` clavaba la barra al llegar a la duración vieja: el bucle la fijaba ahí, la
    // resincronización de arriba la soltaba al ver >700 ms de deriva, y el frame siguiente la volvía a clavar
    // — se veía dar tirones violentos.
    val currentDuration by rememberUpdatedState(durationMs)

    // Avanza por frames mientras reproduce; al pausar, el efecto se cancela y la posición se congela.
    LaunchedEffect(isPlaying, speed) {
        if (isPlaying) {
            var last = 0L
            while (true) {
                withFrameMillis { frame ->
                    if (last != 0L) {
                        val next = smooth + ((frame - last) * speed).toLong()
                        val dur = currentDuration
                        smooth = if (dur > 0) next.coerceAtMost(dur) else next
                    }
                    last = frame
                }
            }
        }
    }

    return smooth
}
