package app.vigroove.android

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.staticCompositionLocalOf

// En desktop no hay system bars / player sheet insets todavía; por defecto sin insets.
val LocalPlayerAwareWindowInsets = staticCompositionLocalOf { WindowInsets(0, 0, 0, 0) }
