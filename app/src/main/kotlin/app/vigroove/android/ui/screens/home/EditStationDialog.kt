package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vigroove.android.R
import app.vigroove.android.service.RadioLibrary
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.utils.center
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.core.data.RadioStation
import app.vigroove.core.ui.LocalAppearance

/**
 * Editor de una emisora ya añadida: nombre y portada.
 *
 * La portada está aquí porque **el directorio no siempre trae una**: el `favicon` de Radio Browser viene
 * vacío en bastantes emisoras, y entonces en el móvil solo se veía el cuadro con la inicial. Poder pegar
 * una URL es la única forma de arreglarlo para esas, igual que en el escritorio.
 *
 * La URL del stream NO se toca aquí a propósito: cambiarla es, en la práctica, otra emisora, y hacerlo
 * desde el mismo sitio donde se corrige una errata invita a romper la que funcionaba. Para eso se añade
 * una nueva y se borra la vieja.
 */
@Composable
fun EditStationDialog(
    station: RadioStation,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current
    var name by remember { mutableStateOf(station.name) }
    var image by remember { mutableStateOf(station.imageUrl.orEmpty()) }

    DefaultDialog(onDismiss = onDismiss, modifier = modifier) {
        BasicText(
            text = stringResource(R.string.edit_station),
            style = typography.s.semiBold.center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )

        // Vista previa: con una URL pegada a mano, ver si carga aquí evita descubrir que estaba mal
        // cuando ya suena en el coche.
        StationArtwork(
            station = station.copy(name = name, imageUrl = image.trim().ifEmpty { null }),
            size = 72.dp
        )
        Spacer(Modifier.height(12.dp))

        Field(
            value = name,
            onValueChange = { name = it },
            hint = stringResource(R.string.station_name)
        )
        Spacer(Modifier.height(8.dp))
        Field(
            value = image,
            onValueChange = { image = it },
            hint = stringResource(R.string.station_image_url)
        )
        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth()
        ) {
            DialogTextButton(text = stringResource(R.string.cancel), onClick = onDismiss)
            DialogTextButton(
                text = stringResource(R.string.confirm),
                primary = true,
                onClick = {
                    RadioLibrary.update(
                        station.copy(
                            // Un nombre en blanco dejaría una fila sin nada en la lista y en el coche; se
                            // vuelve al host, que es lo que ya se usa al añadir una URL pelada.
                            name = name.trim().ifEmpty { RadioLibrary.hostOf(station.streamUrl) },
                            imageUrl = image.trim().ifEmpty { null }
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, colorPalette.background2)
            .background(colorPalette.background1)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = typography.xs.medium.copy(color = colorPalette.text),
            cursorBrush = SolidColor(colorPalette.text),
            decorationBox = { inner ->
                if (value.isEmpty()) BasicText(text = hint, style = typography.xs.secondary)
                inner()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
