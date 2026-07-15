package app.vigroove.compose.persist

import androidx.compose.runtime.Composable

@Composable
actual fun rememberShouldCleanUp(): () -> Boolean = { true }
