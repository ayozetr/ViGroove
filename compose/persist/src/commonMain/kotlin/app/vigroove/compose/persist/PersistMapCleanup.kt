package app.vigroove.compose.persist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

@Composable
fun PersistMapCleanup(prefix: String) {
    val persistMap = LocalPersistMap.current
    val shouldCleanUp = rememberShouldCleanUp()

    DisposableEffect(persistMap) {
        onDispose {
            if (shouldCleanUp()) persistMap?.clean(prefix)
        }
    }
}

/**
 * Devuelve un predicado (evaluado en `onDispose`) que indica si procede limpiar el mapa.
 * En Android evita limpiar durante cambios de configuración; en desktop siempre limpia.
 */
@Composable
expect fun rememberShouldCleanUp(): () -> Boolean
