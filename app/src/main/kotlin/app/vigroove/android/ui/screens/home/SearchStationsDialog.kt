package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.vigroove.core.data.radioStationFromDirectory
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.providers.radiobrowser.RadioBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Buscador de emisoras en el directorio, para el móvil.
 *
 * Abre con las más escuchadas del país en vez de en blanco, y busca con debounce mientras se escribe. La
 * búsqueda **va acotada al país**: sin eso, "Radio 3" devuelve una emisora polaca y "7FM" una libanesa —
 * comprobado, y las tres suenan sin ser la que se busca.
 *
 * Lo que el directorio no tenga se añade por URL desde el otro botón de la cabecera: de las emisoras de
 * este usuario, PuroSabor y LaMueve no están, así que esa vía no es un extra, hace falta.
 */
@Composable
fun SearchStationsDialog(
    onDismiss: () -> Unit,
    onAdd: (List<RadioStation>) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<RadioBrowser.Station>>(emptyList()) }
    var added by remember { mutableStateOf(setOf<String>()) }
    val country = remember { Locale.getDefault().country.ifBlank { "ES" } }

    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(400) // una petición por letra no le hace falta a nadie
        // `Dispatchers.IO` fijo: es una llamada de red puntual desde un diálogo, no hay nada que inyectar.
        @Suppress("InjectDispatcher")
        results = withContext(Dispatchers.IO) {
            runCatching {
                if (query.isBlank()) RadioBrowser.topIn(country) else RadioBrowser.search(query, country)
            }.getOrDefault(emptyList())
        }
    }

    DefaultDialog(onDismiss = onDismiss, modifier = modifier) {
        BasicText(
            text = stringResource(R.string.search_stations),
            style = typography.s.semiBold.center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )

        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = typography.xs.medium.copy(color = colorPalette.text),
            cursorBrush = SolidColor(colorPalette.text),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colorPalette.background2)
                .background(colorPalette.background1)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        )
        Spacer(Modifier.height(8.dp))

        if (results.isEmpty()) BasicText(
            text = stringResource(R.string.no_directory_results),
            style = typography.xxs.secondary.center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
        ) else LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
            items(items = results, key = { it.uuid }) { station ->
                val isAdded = station.uuid in added
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isAdded) {
                            onAdd(
                                listOf(
                                    radioStationFromDirectory(
                                        id = RadioLibrary.newId(),
                                        directoryId = station.uuid,
                                        name = station.name,
                                        streamUrl = station.url,
                                        imageUrl = station.favicon,
                                        tags = station.tags,
                                        country = station.countryCode,
                                        now = System.currentTimeMillis()
                                    )
                                )
                            )
                            added = added + station.uuid
                        }
                        .padding(vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(text = station.name, style = typography.xs.semiBold, maxLines = 1)
                        BasicText(
                            text = listOfNotNull(
                                station.tags.split(',').firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                                station.codec.takeIf { it.isNotBlank() && it != "UNKNOWN" },
                                station.bitrate.takeIf { it > 0 }?.let { "${it}k" }
                            ).joinToString(" · "),
                            style = typography.xxs.secondary,
                            maxLines = 1
                        )
                    }
                    if (isAdded) BasicText(text = "✓", style = typography.xs.semiBold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        DialogTextButton(
            text = stringResource(R.string.done),
            primary = true,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
