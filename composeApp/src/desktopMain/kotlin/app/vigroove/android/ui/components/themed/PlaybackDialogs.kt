package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.cancel
import app.vigroove.composeapp.generated.resources.format_hours
import app.vigroove.composeapp.generated.resources.format_minutes
import app.vigroove.composeapp.generated.resources.format_multiplier
import app.vigroove.composeapp.generated.resources.minimum_speed_value
import app.vigroove.composeapp.generated.resources.no
import app.vigroove.composeapp.generated.resources.playback_speed
import app.vigroove.composeapp.generated.resources.reset
import app.vigroove.composeapp.generated.resources.set
import app.vigroove.composeapp.generated.resources.set_sleep_timer
import app.vigroove.composeapp.generated.resources.sleep_timer_until_song_end
import app.vigroove.composeapp.generated.resources.stop
import app.vigroove.composeapp.generated.resources.stop_sleep_timer_prompt
import app.vigroove.core.data.isRadio
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.PlayerPreferences
import app.vigroove.player.PlayerController
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Temporizador de apagado. Si ya hay uno corriendo, en vez del selector se pregunta si pararlo — es lo
 * que hace el original. La cantidad se elige en pasos de 10 minutos (0..10h), igual que allí.
 */
@Composable
fun SleepTimerDialog(
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    val (_, typography) = LocalAppearance.current
    val millisLeft by controller.sleepTimerMillisLeft.collectAsState()
    val currentItem by controller.currentItem.collectAsState()
    val duration by controller.durationMs.collectAsState()
    // Un directo no acaba nunca: sin duración, "hasta que acabe el tema" no haría nada.
    val hasEnd = duration > 0 && currentItem?.id?.isRadio() != true

    if (millisLeft != null) {
        ConfirmationDialog(
            text = stringResource(Res.string.stop_sleep_timer_prompt),
            cancelText = stringResource(Res.string.no),
            confirmText = stringResource(Res.string.stop),
            onDismiss = onDismiss,
            onConfirm = { controller.cancelSleepTimer() }
        )
        return
    }

    DefaultDialog(onDismiss = onDismiss) {
        // Unidades de 10 minutos: 1 = 10m, 6 = 1h, 60 = 10h (el tope del original).
        var amount by remember { mutableIntStateOf(1) }

        BasicText(
            text = stringResource(Res.string.set_sleep_timer),
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            StepButton(text = "-", enabled = amount > 1) { amount-- }

            Box(contentAlignment = Alignment.Center) {
                // Reserva el ancho del caso más largo para que el número no baile al cambiar.
                BasicText(text = "88h 88m", style = typography.s.semiBold, modifier = Modifier.alpha(0f))
                BasicText(
                    text = "${stringResource(Res.string.format_hours, amount / 6)} " +
                        stringResource(Res.string.format_minutes, (amount % 6) * 10),
                    style = typography.s.semiBold
                )
            }

            StepButton(text = "+", enabled = amount < 60) { amount++ }
        }

        if (hasEnd) SecondaryTextButton(
            text = stringResource(Res.string.sleep_timer_until_song_end),
            onClick = {
                // Lo que le queda al tema está en tiempo DEL TEMA, pero el temporizador cuenta en tiempo de
                // RELOJ: a 0.5× un tema al que le quedan 30 s tarda 60 s de verdad. Sin dividir por la
                // velocidad, "hasta que acabe el tema" acababa antes (o después) que el tema.
                val remaining = controller.durationMs.value - controller.positionMs.value
                val speed = PlayerPreferences.speed.takeIf { it > 0.01f } ?: 1f
                val left = (remaining / speed).toLong()
                if (left > 0) controller.startSleepTimer(left)
                onDismiss()
            },
            modifier = Modifier.padding(vertical = 12.dp)
        )

        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            DialogTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
            DialogTextButton(
                text = stringResource(Res.string.set),
                enabled = amount > 0,
                primary = true,
                onClick = {
                    controller.startSleepTimer(amount * 10 * 60 * 1000L)
                    onDismiss()
                }
            )
        }
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .size(48.dp)
            .background(colorPalette.background0)
    ) {
        BasicText(text = text, style = typography.xs.semiBold)
    }
}

/**
 * Velocidad de reproducción (0..2×, pasos de 0.05).
 *
 * El original ofrece velocidad **y tono** por separado; aquí solo velocidad: libVLC conserva el tono al
 * cambiar el ritmo, así que un control de tono independiente necesitaría montar `scaletempo` a mano.
 */
@Composable
fun PlaybackSpeedDialog(
    controller: PlayerController,
    currentSpeed: Float,
    onDismiss: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    var speed by remember(currentSpeed) { mutableFloatStateOf(currentSpeed) }

    DefaultDialog(onDismiss = onDismiss) {
        BasicText(
            text = stringResource(Res.string.playback_speed),
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        )

        BasicText(
            text = if (speed <= 0.01f) stringResource(Res.string.minimum_speed_value)
            else stringResource(Res.string.format_multiplier, "%.2f".format(speed)),
            style = typography.xs.semiBold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Slider(
            value = speed,
            onValueChange = { speed = (it * 20f).roundToInt() / 20f },
            onValueChangeFinished = { controller.setSpeed(speed) },
            valueRange = 0f..2f,
            steps = 39,
            // Colores del tema, no los de Material: `accent` sigue a la portada del tema en reproducción,
            // así el selector deja de salir morado sobre cualquier fondo.
            colors = SliderDefaults.colors(
                thumbColor = colorPalette.accent,
                activeTrackColor = colorPalette.accent,
                inactiveTrackColor = colorPalette.background2
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
        )

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SecondaryTextButton(
                text = stringResource(Res.string.reset),
                onClick = { speed = 1f; controller.setSpeed(1f) },
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}
