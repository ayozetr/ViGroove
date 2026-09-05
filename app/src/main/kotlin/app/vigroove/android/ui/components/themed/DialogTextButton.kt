package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.disabled
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.primary
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape

@Composable
fun DialogTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false
) {
    val (colorPalette, typography) = LocalAppearance.current

    BasicText(
        text = text,
        style = typography.xs.medium.let {
            when {
                // El orden importa: `primary` va ANTES que `enabled`. Un botón primario deshabilitado
                // conservaba el fondo de acento a todo color y le atenuaba el texto encima, así que se
                // quedaba en un gris oscuro sobre morado que no se leía. El contraste lo da `primary`,
                // y apagarlo es cosa del alfa de abajo.
                primary -> it.primary

                !enabled -> it.disabled

                else -> it
            }
        },
        modifier = modifier
            .clip(36.dp.roundedShape)
            // Deshabilitado se apaga el botón ENTERO —fondo incluido— y no solo su texto. Va antes del
            // `background` porque `alpha` solo afecta a lo que se dibuja después de él en la cadena. Y de
            // paso deja de parecer pulsable, que era la otra mitad del problema.
            .alpha(if (enabled) 1f else 0.4f)
            .background(if (primary) colorPalette.accent else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    )
}
