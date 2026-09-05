package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.medium
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.search
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.tracksTextFocus

/**
 * Lupa de cabecera que filtra la lista de abajo en vivo, como en el original.
 *
 * Colapsada es solo el icono; al pulsarlo se despliega el campo **y se le da el foco**, para poder escribir
 * sin un segundo clic. Cerrar limpia el filtro: dejar la lista filtrada con el campo oculto haría parecer
 * que faltan canciones.
 *
 * El estado vive en quien lo usa ([query]/[onQueryChange]) porque es esa pantalla la que filtra: aquí solo
 * se decide cómo se ve.
 */
@Composable
fun HeaderSearchButton(
    query: String?,
    onQueryChange: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    val focusRequester = remember { FocusRequester() }

    if (query == null) {
        HeaderIconButton(
            icon = Res.drawable.search,
            color = colorPalette.text,
            onClick = { onQueryChange("") },
            modifier = modifier
        )
        return
    }

    // `runCatching`: pedir el foco antes de que el campo esté compuesto lanza, y no merece tumbar la
    // pantalla por un detalle de conveniencia.
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Box(modifier = modifier) {
        BasicTextField(
            value = query,
            onValueChange = { onQueryChange(it) },
            singleLine = true,
            maxLines = 1,
            textStyle = typography.xs.medium.copy(color = colorPalette.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions.Default,
            cursorBrush = SolidColor(colorPalette.text),
            modifier = Modifier
                .width(180.dp)
                .padding(end = 4.dp)
                .focusRequester(focusRequester)
                // Imprescindible: sin esto los atajos globales (M, L, S…) se dispararían al escribir aquí.
                .tracksTextFocus()
        )
    }

    HeaderIconButton(
        icon = Res.drawable.close,
        color = colorPalette.text,
        onClick = { onQueryChange(null) }
    )
}

/** ¿Casa [query] con el título o el artista? Sin filtro (null/vacío) pasa todo. */
fun matchesFilter(query: String?, title: String?, authors: String?): Boolean {
    val needle = query?.trim()?.lowercase()
    if (needle.isNullOrEmpty()) return true
    return title?.lowercase()?.contains(needle) == true ||
        authors?.lowercase()?.contains(needle) == true
}
