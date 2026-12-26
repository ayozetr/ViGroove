package app.vigroove.android.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.Switch
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.cancel
import app.vigroove.composeapp.generated.resources.classic_player_layout_name
import app.vigroove.composeapp.generated.resources.color_mode_dark
import app.vigroove.composeapp.generated.resources.color_mode_light
import app.vigroove.composeapp.generated.resources.color_mode_system
import app.vigroove.composeapp.generated.resources.color_source_default
import app.vigroove.composeapp.generated.resources.color_source_dynamic
import app.vigroove.composeapp.generated.resources.color_source_material_you
import app.vigroove.composeapp.generated.resources.darkness_amoled
import app.vigroove.composeapp.generated.resources.darkness_normal
import app.vigroove.composeapp.generated.resources.darkness_pureblack
import app.vigroove.composeapp.generated.resources.new_player_layout_name
import app.vigroove.composeapp.generated.resources.none
import app.vigroove.composeapp.generated.resources.thumbnail_roundness_heavier
import app.vigroove.composeapp.generated.resources.thumbnail_roundness_heaviest
import app.vigroove.composeapp.generated.resources.thumbnail_roundness_heavy
import app.vigroove.composeapp.generated.resources.thumbnail_roundness_light
import app.vigroove.composeapp.generated.resources.thumbnail_roundness_medium
import app.vigroove.core.ui.ColorMode
import app.vigroove.core.ui.ColorSource
import app.vigroove.core.ui.Darkness
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.ThumbnailRoundness
import app.vigroove.core.ui.utils.dialogPadding
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.PlayerPreferences
import org.jetbrains.compose.resources.stringResource

/**
 * Contenedor de una categoría de ajustes: fondo [background0], scroll vertical, cabecera con el título
 * y una descripción opcional. Réplica de `SettingsCategoryScreen` del original (sin los insets del
 * reproductor, que no aplican en escritorio).
 */
@Composable
fun SettingsCategoryScreen(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        modifier = modifier
            .background(colorPalette.background0)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Header(title = title)

        description?.let {
            BasicText(
                text = it,
                style = typography.s.secondary,
                modifier = Modifier
                    .padding(start = 16.dp)
                    .padding(horizontal = 16.dp)
            )
            SettingsGroupSpacer()
        }

        content()
    }
}

@Composable
fun SettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    important: Boolean = false,
    trailingContent: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) = Column(modifier = modifier.fillMaxWidth()) {
    Row {
        Column {
            SettingsEntryGroupText(title = title)

            description?.let {
                SettingsDescription(text = it, important = important)
            }
        }

        trailingContent?.let {
            Spacer(Modifier.weight(1f))
            it()
        }
    }

    content()

    SettingsGroupSpacer()
}

@Composable
fun SettingsEntryGroupText(
    title: String,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    BasicText(
        text = title,
        style = typography.xs.semiBold.copy(color = colorPalette.accent),
        modifier = modifier
            .padding(start = 16.dp)
            .padding(horizontal = 16.dp)
    )
}

@Composable
fun SettingsDescription(
    text: String,
    modifier: Modifier = Modifier,
    important: Boolean = false
) {
    val (colorPalette, typography) = LocalAppearance.current

    BasicText(
        text = text,
        style = if (important) typography.xxs.semiBold.copy(color = colorPalette.red)
        else typography.xxs.secondary,
        modifier = modifier
            .padding(start = 16.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
fun SettingsGroupSpacer(modifier: Modifier = Modifier) = Spacer(modifier = modifier.height(16.dp))

@Composable
fun SettingsEntry(
    title: String,
    // `null` = fila INFORMATIVA, no clicable. Sin esto, para enseñar un dato había que pasar un `onClick`
    // de mentira, y salía una fila con aspecto de botón que no hacía nada — o peor, algo inesperado.
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    text: String? = null,
    isEnabled: Boolean = true,
    trailingContent: @Composable (() -> Unit)? = null
) = Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
        .clip(RoundedCornerShape(25))
        .let { if (onClick != null) it.clickable(enabled = isEnabled, onClick = onClick) else it }
        .alpha(if (isEnabled) 1f else 0.5f)
        .padding(start = 32.dp, end = 16.dp)
        .padding(vertical = 16.dp)
        .fillMaxWidth()
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(modifier = Modifier.weight(1f)) {
        BasicText(
            text = title,
            style = typography.xs.semiBold.copy(color = colorPalette.text)
        )

        if (text != null) BasicText(
            text = text,
            style = typography.xs.semiBold.secondary
        )
    }

    trailingContent?.invoke()
}

@Composable
fun SwitchSettingsEntry(
    title: String,
    text: String?,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) = SettingsEntry(
    modifier = modifier,
    title = title,
    text = text,
    onClick = { onCheckedChange(!isChecked) },
    isEnabled = isEnabled
) {
    Switch(isChecked = isChecked)
}

@Composable
fun <T> ValueSelectorSettingsEntry(
    title: String,
    selectedValue: T,
    values: List<T>,
    onValueSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    isEnabled: Boolean = true,
    valueText: @Composable (T) -> String = { it.toString() },
    trailingContent: (@Composable () -> Unit)? = null
) {
    var isShowingDialog by remember { mutableStateOf(false) }

    if (isShowingDialog) ValueSelectorDialog(
        onDismiss = { isShowingDialog = false },
        title = title,
        selectedValue = selectedValue,
        values = values,
        onValueSelect = onValueSelect,
        valueText = valueText
    )

    SettingsEntry(
        modifier = modifier,
        title = title,
        text = text ?: valueText(selectedValue),
        onClick = { isShowingDialog = true },
        isEnabled = isEnabled,
        trailingContent = trailingContent
    )
}

@Composable
inline fun <reified T : Enum<T>> EnumValueSelectorSettingsEntry(
    title: String,
    selectedValue: T,
    noinline onValueSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    // Por defecto, todos los valores del enum. Se puede acotar porque **no todos valen en escritorio**:
    // `ColorSource.MaterialYou` no tiene de dónde sacar el acento del sistema y se comportaba igual que
    // `Default` — una opción que el usuario elegía y no cambiaba nada.
    values: List<T> = enumValues<T>().toList(),
    noinline valueText: @Composable (T) -> String = { it.name },
    noinline trailingContent: (@Composable () -> Unit)? = null
) = ValueSelectorSettingsEntry(
    title = title,
    selectedValue = selectedValue,
    values = values,
    onValueSelect = onValueSelect,
    modifier = modifier,
    isEnabled = isEnabled,
    valueText = valueText,
    trailingContent = trailingContent
)

/**
 * Diálogo de selección de valor: lista todos los valores con una etiqueta legible y un radio-button
 * (relleno = seleccionado). Réplica de `ValueSelectorDialog` del original.
 */
@Composable
fun <T> ValueSelectorDialog(
    onDismiss: () -> Unit,
    title: String,
    selectedValue: T,
    values: List<T>,
    onValueSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    valueText: @Composable (T) -> String = { it.toString() }
) = Dialog(onDismissRequest = onDismiss) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        modifier = modifier
            .dialogPadding()
            .background(color = colorPalette.background1, shape = 8.dp.roundedShape)
            .padding(vertical = 16.dp)
    ) {
        BasicText(
            text = title,
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        )

        Column(
            modifier = Modifier
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            values.forEach { value ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .clickable {
                            onDismiss()
                            onValueSelect(value)
                        }
                        .padding(vertical = 12.dp, horizontal = 24.dp)
                        .fillMaxWidth()
                ) {
                    if (selectedValue == value) Canvas(
                        modifier = Modifier
                            .size(18.dp)
                            .background(color = colorPalette.accent, shape = CircleShape)
                    ) {
                        drawCircle(
                            color = colorPalette.onAccent,
                            radius = 4.dp.toPx(),
                            center = size.center
                        )
                    } else Spacer(
                        modifier = Modifier
                            .size(18.dp)
                            .border(width = 1.dp, color = colorPalette.textDisabled, shape = CircleShape)
                    )

                    BasicText(
                        text = valueText(value),
                        style = typography.xs.medium
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.End)
                .padding(end = 24.dp)
        ) {
            DialogTextButton(
                text = stringResource(Res.string.cancel),
                onClick = onDismiss
            )
        }
    }
}

/* ------------------------- Etiquetas localizadas de los enums ------------------------- */

val ColorSource.nameLocalized
    @Composable get() = stringResource(
        when (this) {
            ColorSource.Default -> Res.string.color_source_default
            ColorSource.Dynamic -> Res.string.color_source_dynamic
            ColorSource.MaterialYou -> Res.string.color_source_material_you
        }
    )

val ColorMode.nameLocalized
    @Composable get() = stringResource(
        when (this) {
            ColorMode.System -> Res.string.color_mode_system
            ColorMode.Light -> Res.string.color_mode_light
            ColorMode.Dark -> Res.string.color_mode_dark
        }
    )

val Darkness.nameLocalized
    @Composable get() = stringResource(
        when (this) {
            Darkness.Normal -> Res.string.darkness_normal
            Darkness.AMOLED -> Res.string.darkness_amoled
            Darkness.PureBlack -> Res.string.darkness_pureblack
        }
    )

val ThumbnailRoundness.nameLocalized
    @Composable get() = stringResource(
        when (this) {
            ThumbnailRoundness.None -> Res.string.none
            ThumbnailRoundness.Light -> Res.string.thumbnail_roundness_light
            ThumbnailRoundness.Medium -> Res.string.thumbnail_roundness_medium
            ThumbnailRoundness.Heavy -> Res.string.thumbnail_roundness_heavy
            ThumbnailRoundness.Heavier -> Res.string.thumbnail_roundness_heavier
            ThumbnailRoundness.Heaviest -> Res.string.thumbnail_roundness_heaviest
        }
    )

/**
 * Ajuste numérico: abre un diálogo con el valor actual y solo acepta enteros dentro de [range].
 * Equivalente del `IntSettingsEntry` del original (que usa un `NumberFieldDialog`).
 */
@Composable
fun IntSettingsEntry(
    title: String,
    text: String,
    currentValue: Int,
    setValue: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) {
    var isShowingDialog by remember { mutableStateOf(false) }

    if (isShowingDialog) TextFieldDialog(
        hintText = title,
        initialTextInput = currentValue.toString(),
        onDismiss = { isShowingDialog = false },
        onAccept = { input ->
            input.toIntOrNull()?.let(setValue)
            isShowingDialog = false
        },
        isTextInputValid = { it.toIntOrNull() in range }
    )

    SettingsEntry(
        modifier = modifier,
        title = title,
        text = text,
        isEnabled = isEnabled,
        onClick = { isShowingDialog = true },
        trailingContent = { BasicText(text = currentValue.toString(), style = LocalAppearance.current.typography.s.semiBold) }
    )
}

val PlayerPreferences.PlayerLayout.nameLocalized
    @Composable get() = stringResource(
        when (this) {
            PlayerPreferences.PlayerLayout.Classic -> Res.string.classic_player_layout_name
            PlayerPreferences.PlayerLayout.New -> Res.string.new_player_layout_name
        }
    )
