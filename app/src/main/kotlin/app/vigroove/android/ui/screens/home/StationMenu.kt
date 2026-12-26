package app.vigroove.android.ui.screens.home

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.vigroove.android.LocalPlayerServiceBinder
import app.vigroove.android.R
import app.vigroove.android.service.RadioLibrary
import app.vigroove.android.service.asMediaItem
import app.vigroove.android.ui.components.themed.ConfirmationDialog
import app.vigroove.android.ui.components.themed.Menu
import app.vigroove.android.ui.components.themed.MenuEntry
import app.vigroove.android.utils.enqueue
import app.vigroove.android.utils.forcePlay
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.android.utils.toast
import app.vigroove.core.data.RadioStation
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance

/**
 * Menú de una emisora, el que sale al mantenerla pulsada.
 *
 * Antes mantener pulsado **borraba la emisora en el acto**: la acción más destructiva de la pestaña, sin
 * confirmación y sin forma de deshacerla, colgando del gesto que la gente hace sin querer al desplazarse.
 * Ahora ese gesto abre esto, y borrar es una entrada más que además pide confirmación.
 */
@Composable
fun StationMenu(
    station: RadioStation,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current

    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (editing) EditStationDialog(
        station = station,
        onDismiss = {
            editing = false
            onDismiss()
        }
    )

    if (deleting) ConfirmationDialog(
        text = stringResource(R.string.format_delete_station_confirm, station.name),
        onDismiss = { deleting = false },
        onConfirm = {
            RadioLibrary.remove(station.id)
            onDismiss()
        }
    )

    Menu(modifier = modifier) {
        // Cabecera con la portada: en una lista de emisoras que se parecen entre sí, es lo que confirma
        // sobre cuál se ha abierto el menú antes de darle a borrar.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            StationArtwork(station = station, size = Dimensions.thumbnails.song)
            Spacer(Modifier.width(12.dp))
            Column {
                BasicText(text = station.name, style = typography.xs.semiBold, maxLines = 2)
                station.tags?.takeIf { it.isNotBlank() }?.let {
                    BasicText(text = it, style = typography.xxs.secondary, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        MenuEntry(
            icon = R.drawable.play,
            text = stringResource(R.string.play),
            onClick = {
                onDismiss()
                binder?.stopRadio()
                binder?.player?.forcePlay(station.asMediaItem())
            }
        )

        MenuEntry(
            icon = R.drawable.enqueue,
            text = stringResource(R.string.enqueue),
            onClick = {
                onDismiss()
                binder?.player?.enqueue(station.asMediaItem())
            }
        )

        MenuEntry(
            icon = if (station.favorite) R.drawable.heart else R.drawable.heart_outline,
            text = stringResource(
                if (station.favorite) R.string.unmark_as_favorite else R.string.mark_as_favorite
            ),
            onClick = {
                onDismiss()
                RadioLibrary.toggleFavorite(station.id)
            }
        )

        MenuEntry(
            icon = R.drawable.pencil,
            text = stringResource(R.string.edit_station),
            onClick = { editing = true }
        )

        MenuEntry(
            icon = R.drawable.share_social,
            text = stringResource(R.string.copy_stream_url),
            // Sirve para pasarle una emisora a alguien, y también para poder mirar la URL cuando una deja
            // de sonar sin tener que abrir el fichero desde un ordenador.
            secondaryText = station.streamUrl,
            onClick = {
                onDismiss()
                context.getSystemService<ClipboardManager>()
                    ?.setPrimaryClip(ClipData.newPlainText(station.name, station.streamUrl))
                context.toast(R.string.copied_to_clipboard)
            }
        )

        MenuEntry(
            icon = R.drawable.trash,
            text = stringResource(R.string.delete),
            onClick = { deleting = true }
        )
    }
}
