package app.vigroove.core.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Whether to lay things out side by side. Derived from the window and not from the screen, so it works
 * the same on Android, split screen included, and on Desktop.
 */
val isLandscape: Boolean
    @Composable
    get() = windowSize.fitsSideBySide

@Composable
fun isCompositionLaunched(): Boolean {
    var isLaunched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isLaunched = true
    }
    return isLaunched
}
