package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.vigroove.android.utils.center
import app.vigroove.android.utils.disabled
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.primary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.cancel
import app.vigroove.composeapp.generated.resources.confirm
import app.vigroove.composeapp.generated.resources.done
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.dialogPadding
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.tracksTextFocus
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/*
 * Diálogos temáticos de escritorio (port de `Dialog.kt` del original). Como en escritorio no hay
 * un `TextField` propio, el de texto se construye con `BasicTextField` + hint, igual que el buscador.
 */

/**
 * Contenedor base de los diálogos: `Column` sobre `background1` con esquinas redondeadas.
 *
 * [wide] = el diálogo se ajusta a SU contenido en vez de al ancho por defecto de la plataforma. Necesario
 * para los diálogos anchos (p. ej. la revisión del import): con el ancho por defecto, un contenido más
 * grande se comprime y los botones acaban recortados e ilegibles.
 */
@Composable
fun DefaultDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    horizontalPadding: Dp = 24.dp,
    wide: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) = Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = !wide)
) {
    Column(
        horizontalAlignment = horizontalAlignment,
        // Un diálogo `wide` deja menos margen: en ventanas pequeñas, 48dp por lado se comen el alto
        // disponible y Compose comprime el contenido (los botones se quedan sin sitio y no se leen).
        modifier = modifier
            .let { if (wide) it.padding(all = 20.dp) else it.dialogPadding() }
            .background(color = LocalAppearance.current.colorPalette.background1, shape = 8.dp.roundedShape)
            .padding(horizontal = horizontalPadding, vertical = 16.dp),
        content = content
    )
}

/** Diálogo con un campo de texto (crear/renombrar playlist, etc.). */
@Composable
fun TextFieldDialog(
    hintText: String,
    onDismiss: () -> Unit,
    onAccept: (String) -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String = stringResource(Res.string.cancel),
    doneText: String = stringResource(Res.string.done),
    initialTextInput: String = "",
    singleLine: Boolean = true,
    maxLines: Int = 1,
    onCancel: () -> Unit = onDismiss,
    isTextInputValid: (String) -> Boolean = { it.isNotEmpty() }
) = DefaultDialog(
    onDismiss = onDismiss,
    modifier = modifier
) {
    val focusRequester = remember { FocusRequester() }
    val (colorPalette, typography) = LocalAppearance.current

    var value by rememberSaveable(initialTextInput) { mutableStateOf(initialTextInput) }

    LaunchedEffect(Unit) {
        delay(300)
        focusRequester.requestFocus()
    }

    fun accept() {
        if (isTextInputValid(value)) {
            onDismiss()
            onAccept(value)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.padding(all = 16.dp).fillMaxWidth()
    ) {
        if (value.isEmpty()) BasicText(
            text = hintText,
            style = typography.xs.semiBold.center.copy(color = colorPalette.textDisabled),
            maxLines = maxLines
        )
        BasicTextField(
            value = value,
            onValueChange = { value = it },
            textStyle = typography.xs.semiBold.center,
            singleLine = singleLine,
            maxLines = maxLines,
            cursorBrush = SolidColor(colorPalette.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { accept() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).tracksTextFocus()
        )
    }

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth()
    ) {
        DialogTextButton(text = cancelText, onClick = onCancel)
        DialogTextButton(text = doneText, primary = true, onClick = { accept() })
    }
}

/** Diálogo de confirmación (borrar playlist, etc.). */
@Composable
fun ConfirmationDialog(
    text: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    cancelText: String = stringResource(Res.string.cancel),
    confirmText: String = stringResource(Res.string.confirm),
    onCancel: () -> Unit = onDismiss
) = DefaultDialog(
    onDismiss = onDismiss,
    modifier = modifier
) {
    val (_, typography) = LocalAppearance.current

    BasicText(
        text = text,
        style = typography.xs.medium.center,
        modifier = Modifier
            .weight(weight = 1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(all = 16.dp)
    )

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth()
    ) {
        DialogTextButton(
            text = cancelText,
            onClick = { onCancel(); onDismiss() }
        )
        DialogTextButton(
            text = confirmText,
            primary = true,
            onClick = { onConfirm(); onDismiss() }
        )
    }
}

/** Botón de acción de diálogo (Cancelar/Aceptar). Centralizado aquí y reutilizado por Ajustes. */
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
