package app.vigroove.compose.routing

import androidx.compose.runtime.Composable

/**
 * Devuelve la acción de "volver atrás" del sistema. En Android delega en el
 * `OnBackPressedDispatcher`; en desktop (sin back de sistema) usa el [fallback]
 * (que normalmente hace pop del router).
 */
@Composable
expect fun rememberSystemBack(fallback: () -> Unit): () -> Unit
