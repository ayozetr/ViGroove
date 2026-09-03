package app.vigroove.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged

/**
 * Rastrea si hay ALGÚN campo de texto editable con el foco.
 *
 * El atajo global de Espacio = play/pausa vive en `onPreviewKeyEvent` (fase descendente) para adelantarse a
 * un botón enfocado que si no captura el Espacio como click. Pero eso también se lo quitaba a los campos de
 * texto: escribir "my mix" en el nombre de una playlist metía "mymix" y togglaba la reproducción. Con este
 * contador, el atajo se salta cuando hay un campo de texto enfocado (diálogos, búsqueda, importador…).
 */
object TextFieldFocus {
    private var count by mutableStateOf(0)
    val isAnyFocused get() = count > 0
    internal fun acquire() { count++ }
    internal fun release() { if (count > 0) count-- }
}

/** Se aplica al `Modifier` de cualquier campo de texto: mantiene el contador global de foco de forma robusta. */
fun Modifier.tracksTextFocus(): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Si el campo desaparece mientras tiene el foco (cerrar el diálogo), se libera igual para no dejar el
    // contador atascado en >0.
    DisposableEffect(Unit) {
        onDispose { if (focused) TextFieldFocus.release() }
    }
    onFocusChanged { state ->
        if (state.isFocused != focused) {
            focused = state.isFocused
            if (focused) TextFieldFocus.acquire() else TextFieldFocus.release()
        }
    }
}
