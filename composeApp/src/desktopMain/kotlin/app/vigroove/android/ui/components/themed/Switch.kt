package app.vigroove.android.ui.components.themed

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.center
import androidx.compose.ui.unit.dp
import app.vigroove.core.ui.LocalAppearance

/**
 * Toggle animado de ViTune: pista redondeada (accent/background1) + perilla circular
 * (onAccent/textDisabled) que se desliza 12↔36dp. Réplica del `Switch` original con el
 * `drawCircle` de Compose (sin `nativeCanvas` de Android) para ser multiplataforma.
 */
@Composable
fun Switch(
    isChecked: Boolean,
    modifier: Modifier = Modifier
) {
    val (colorPalette) = LocalAppearance.current

    val transition = updateTransition(targetState = isChecked, label = "switch")

    val backgroundColor by transition.animateColor(label = "bg") {
        if (it) colorPalette.accent else colorPalette.background1
    }
    val knobColor by transition.animateColor(label = "knob") {
        if (it) colorPalette.onAccent else colorPalette.textDisabled
    }
    val offset by transition.animateDp(label = "offset") {
        if (it) 36.dp else 12.dp
    }

    Canvas(modifier = modifier.size(width = 48.dp, height = 24.dp)) {
        drawRoundRect(
            color = backgroundColor,
            cornerRadius = CornerRadius(x = 12.dp.toPx(), y = 12.dp.toPx())
        )
        drawCircle(
            color = knobColor,
            radius = 8.dp.toPx(),
            center = size.center.copy(x = offset.toPx())
        )
    }
}
