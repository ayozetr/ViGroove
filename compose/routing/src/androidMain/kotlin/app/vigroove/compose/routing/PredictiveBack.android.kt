package app.vigroove.compose.routing

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException

@Composable
actual fun CallbackPredictiveBackHandler(
    enabled: Boolean,
    onStart: () -> Unit,
    onProgress: (Float) -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit
) = PredictiveBackHandler(enabled = enabled) { progress ->
    onStart()

    // The meaning of CancellationException is different here (normally CancellationExceptions should be rethrowed)
    @Suppress("SwallowedException")
    try {
        progress.collect {
            onProgress(it.progress)
        }
        onFinish()
    } catch (e: CancellationException) {
        onCancel()
    }
}

@Composable
actual fun rememberSystemBack(fallback: () -> Unit): () -> Unit {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    return { backDispatcher?.onBackPressed() ?: fallback() }
}
