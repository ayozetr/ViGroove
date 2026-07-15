package app.vigroove.core.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Landscape when the window is wider than it is tall. Derived from [LocalWindowInfo], which is
 * multiplatform, so it works identically on Android (full-screen window) and Desktop.
 */
val isLandscape: Boolean
    @Composable
    get() = with(LocalWindowInfo.current.containerSize) { width >= height }

@Composable
fun isCompositionLaunched(): Boolean {
    var isLaunched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isLaunched = true
    }
    return isLaunched
}
