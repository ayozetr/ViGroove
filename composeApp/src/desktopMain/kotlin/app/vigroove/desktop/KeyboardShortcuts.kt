package app.vigroove.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import app.vigroove.desktop.data.AppearancePreferences
import app.vigroove.desktop.data.PlayerPreferences
import app.vigroove.desktop.data.UI_SCALE_RANGE
import app.vigroove.player.AudioEffects
import app.vigroove.player.PlayerController

/**
 * Atajos de teclado del escritorio.
 *
 * Antes solo existía el Espacio. Un reproductor de escritorio se maneja con el teclado, así que aquí van
 * los que se esperan de uno: transporte, volumen, salto fino y las acciones frecuentes.
 *
 *  - `Espacio` reproducir/pausar · `Ctrl+Derecha`/`Ctrl+Izquierda` siguiente/anterior
 *  - `Derecha`/`Izquierda` saltar 5 s (con `Shift`, 30 s)
 *  - `Arriba`/`Abajo` volumen ±5 · `M` silenciar (recuerda el volumen anterior)
 *  - `Ctrl+F` buscar · `L` me gusta · `S` barajar la cola · `Ctrl+Q` salir
 *  - `Ctrl` `+`/`-` agrandar o encoger la interfaz · `Ctrl+0` volver al tamaño nativo
 *
 * **Ninguno actúa con un campo de texto enfocado.** Es la misma guarda que ya tenía el Espacio: sin ella,
 * escribir "salsa" en el buscador silenciaba, daba like y barajaba la cola por el camino. La única
 * excepción es `Ctrl+F`, que lleva modificador y no puede confundirse con teclear.
 */
object KeyboardShortcuts {

    /** Cuánto cambia la escala de la interfaz por pulsación de `Ctrl` `+` / `-`. */
    private const val UI_SCALE_STEP = 0.1f

    private const val SEEK_STEP_MS = 5_000L
    private const val SEEK_STEP_LARGE_MS = 30_000L
    private const val VOLUME_STEP = 5

    /**
     * Procesa una pulsación. Devuelve `true` si el atajo se ha consumido (y no debe seguir propagándose).
     *
     * [onSearch] y [onToggleLike] los pone la ventana porque dependen de la navegación y del tema en curso,
     * que aquí no se conocen.
     */
    @Suppress("CyclomaticComplexMethod", "ReturnCount") // una tabla de atajos: una rama por tecla
    fun handle(
        event: KeyEvent,
        controller: PlayerController,
        onSearch: () -> Unit,
        onToggleLike: () -> Unit,
        onQuit: () -> Unit
    ): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val group = shortcutGroup(
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            meta = event.isMetaPressed
        ) ?: return false

        // Ctrl+F y Ctrl+Q van ANTES de la guarda de foco: llevan modificador, así que no se confunden con
        // escribir, y buscar mientras ya estás escribiendo es justo lo que se espera.
        if (group == ShortcutGroup.Ctrl) {
            when (event.key) {
                Key.F -> {
                    onSearch()
                    return true
                }

                Key.Q -> {
                    onQuit()
                    return true
                }

                // Zoom de la interfaz, como en cualquier navegador. Se llega antes aquí que a Ajustes, y
                // es donde la gente lo busca. `Equals` y `Plus` son la MISMA tecla según el teclado: en el
                // español el "+" está sin Shift, en el inglés hace falta Shift sobre "=". Se aceptan las
                // dos, y también las del teclado numérico.
                Key.Equals, Key.Plus, Key.NumPadAdd -> {
                    AppearancePreferences.uiScale =
                        (AppearancePreferences.uiScale + UI_SCALE_STEP).coerceIn(UI_SCALE_RANGE)
                    return true
                }

                Key.Minus, Key.NumPadSubtract -> {
                    AppearancePreferences.uiScale =
                        (AppearancePreferences.uiScale - UI_SCALE_STEP).coerceIn(UI_SCALE_RANGE)
                    return true
                }

                // Ctrl+0 vuelve al tamaño nativo. Sin esto, pasarse de escala grande deja los ajustes
                // ilegibles y no hay forma de volver salvo borrar el fichero de preferencias.
                Key.Zero, Key.NumPad0 -> {
                    AppearancePreferences.uiScale = 1f
                    return true
                }

                Key.DirectionRight -> {
                    controller.next()
                    return true
                }

                Key.DirectionLeft -> {
                    controller.previous()
                    return true
                }

                // Con Ctrl y sin atajo propio NO se sigue: Ctrl+S barajaba la cola y Ctrl+L daba "me gusta".
                else -> return false
            }
        }

        // A partir de aquí son teclas sueltas: nunca mientras se escribe.
        if (TextFieldFocus.isAnyFocused) return false

        val step = if (event.isShiftPressed) SEEK_STEP_LARGE_MS else SEEK_STEP_MS
        return when (event.key) {
            Key.Spacebar -> {
                controller.playPause()
                true
            }

            Key.DirectionRight -> {
                controller.seekTo(controller.positionMs.value + step)
                true
            }

            Key.DirectionLeft -> {
                controller.seekTo((controller.positionMs.value - step).coerceAtLeast(0))
                true
            }

            Key.DirectionUp -> {
                changeVolume(VOLUME_STEP)
                true
            }

            Key.DirectionDown -> {
                changeVolume(-VOLUME_STEP)
                true
            }

            Key.M -> {
                AudioEffects.toggleMute()
                true
            }

            Key.L -> {
                onToggleLike()
                true
            }

            Key.S -> {
                controller.shuffleQueue()
                true
            }

            else -> false
        }
    }

    // Silenciar y volumen los lleva `AudioEffects`, que ya guarda la preferencia y recuerda el último
    // valor audible. Repetir esa lógica aquí habría dado dos ideas distintas de "silenciado".
    private fun changeVolume(delta: Int) =
        AudioEffects.setVolume((PlayerPreferences.volume + delta).coerceIn(0, 100))
}

/** A qué tabla de atajos va una pulsación según sus modificadores. */
internal enum class ShortcutGroup { Plain, Ctrl }

/**
 * `null` = no es para nosotros. Con Alt o Meta manda el escritorio, y Ctrl+Alt es además como llega **AltGr**
 * en Windows: sin descartarlo, escribir "€" o "@" contaba como un atajo con Ctrl.
 */
internal fun shortcutGroup(ctrl: Boolean, alt: Boolean, meta: Boolean): ShortcutGroup? = when {
    alt || meta -> null
    ctrl -> ShortcutGroup.Ctrl
    else -> ShortcutGroup.Plain
}
