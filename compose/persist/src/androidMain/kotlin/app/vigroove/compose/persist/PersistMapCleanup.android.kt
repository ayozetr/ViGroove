package app.vigroove.compose.persist

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberShouldCleanUp(): () -> Boolean {
    val context = LocalContext.current
    return { context.findActivityNullable()?.isChangingConfigurations == false }
}

fun Context.findActivityNullable(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
