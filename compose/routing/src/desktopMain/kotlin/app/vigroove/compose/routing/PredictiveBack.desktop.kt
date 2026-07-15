package app.vigroove.compose.routing

import androidx.compose.runtime.Composable

// Desktop no tiene "predictive back" del sistema: no-op.
@Composable
actual fun CallbackPredictiveBackHandler(
    enabled: Boolean,
    onStart: () -> Unit,
    onProgress: (Float) -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit
) = Unit

@Composable
actual fun rememberSystemBack(fallback: () -> Unit): () -> Unit = fallback
