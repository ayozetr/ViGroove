package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.error_message
import app.vigroove.composeapp.generated.resources.retry
import app.vigroove.core.ui.LocalAppearance
import org.jetbrains.compose.resources.stringResource

/** Lo que se enseña cuando una carga de red falla: el aviso y un botón para volver a intentarlo. */
@Composable
fun LoadError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = stringResource(Res.string.error_message)
) {
    val (_, typography) = LocalAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().padding(all = 16.dp)
    ) {
        BasicText(text = text, style = typography.s.secondary.center)
        SecondaryTextButton(text = stringResource(Res.string.retry), onClick = onRetry)
    }
}
