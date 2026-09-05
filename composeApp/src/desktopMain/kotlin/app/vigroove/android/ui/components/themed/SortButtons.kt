package app.vigroove.android.ui.components.themed

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.arrow_up
import app.vigroove.core.data.enums.SortOrder
import app.vigroove.core.ui.LocalAppearance
import org.jetbrains.compose.resources.DrawableResource

// Botones de ordenación de cabecera.
//
// Vivían privados dentro de `HomeScreenDesktop`, así que el resto de listas (Favoritos, Offline, Historial…)
// no podían usarlos y se quedaron con el orden clavado en el código. Aquí son compartidos, que es lo que
// permite dar controles de orden a las listas integradas sin duplicar el aspecto.

/** Botón de criterio de orden (icono tintado text/textDisabled), como en el original. */
@Composable
fun SortIconButton(
    icon: DrawableResource,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette) = LocalAppearance.current
    HeaderIconButton(
        icon = icon,
        color = if (selected) colorPalette.text else colorPalette.textDisabled,
        onClick = onClick,
        modifier = modifier
    )
}

/** Botón de sentido de orden: flecha que rota 180° para ascendente/descendente. */
@Composable
fun OrderIconButton(order: SortOrder, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (colorPalette) = LocalAppearance.current
    HeaderIconButton(
        icon = Res.drawable.arrow_up,
        color = colorPalette.text,
        onClick = onClick,
        modifier = modifier.graphicsLayer { rotationZ = if (order == SortOrder.Ascending) 0f else 180f }
    )
}

/** Invierte el sentido de ordenación. */
fun SortOrder.flip() = if (this == SortOrder.Ascending) SortOrder.Descending else SortOrder.Ascending
