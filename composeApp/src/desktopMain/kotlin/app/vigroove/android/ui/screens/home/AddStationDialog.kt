package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.ui.components.themed.LoadError
import app.vigroove.android.utils.center
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.add_station
import app.vigroove.composeapp.generated.resources.add_station_manually
import app.vigroove.composeapp.generated.resources.cancel
import app.vigroove.composeapp.generated.resources.done
import app.vigroove.composeapp.generated.resources.edit_station
import app.vigroove.composeapp.generated.resources.format_stations_added
import app.vigroove.composeapp.generated.resources.no_directory_results
import app.vigroove.composeapp.generated.resources.paste_many_urls
import app.vigroove.composeapp.generated.resources.search_stations
import app.vigroove.composeapp.generated.resources.station_image
import app.vigroove.composeapp.generated.resources.station_name
import app.vigroove.composeapp.generated.resources.station_unreachable
import app.vigroove.composeapp.generated.resources.station_url
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.parseStationLines
import app.vigroove.core.data.radioStationFromDirectory
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.RadioLibrary
import app.vigroove.desktop.tracksTextFocus
import app.vigroove.providers.radiobrowser.RadioBrowser
import app.vigroove.providers.radiobrowser.RadioMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** Campo de texto con marco, del estilo del resto de diálogos. */
@Composable
private fun DialogField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Int = 0
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(modifier = modifier.fillMaxWidth()) {
        BasicText(text = hint, style = typography.xxs.secondary.copy(color = colorPalette.textSecondary))
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = typography.xs.medium.copy(color = colorPalette.text),
            cursorBrush = SolidColor(colorPalette.text),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (minHeight > 0) minHeight.dp else 0.dp)
                .border(1.dp, colorPalette.background2, 8.dp.roundedShape)
                .background(colorPalette.background1, 8.dp.roundedShape)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                // Sin esto, escribir una URL dispararía los atajos globales (M, L, S…).
                .tracksTextFocus()
        )
    }
}

/**
 * Añadir emisoras: **buscar en el directorio** como vía principal, y pegar URLs como salida cuando el
 * directorio no la tiene.
 *
 * Ese reparto no es estético, sale de comprobarlo: de las emisoras del usuario, Rumberos y Kiss FM están en
 * Radio Browser, pero **PuroSabor y LaMueve no**, y el catálogo canario entero son 16 con duplicados. Para
 * emisoras locales pequeñas, pegar la URL es la única vía — por eso sigue estando, aunque en segundo plano.
 */
@Composable
fun AddStationDialog(
    onDismiss: () -> Unit,
    onAdd: (List<RadioStation>) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    var manual by remember { mutableStateOf(false) }

    DefaultDialog(onDismiss = onDismiss, modifier = modifier) {
        BasicText(
            text = stringResource(if (manual) Res.string.add_station_manually else Res.string.add_station),
            style = typography.s.semiBold.center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )

        if (manual) ManualStationForm(onAdd = onAdd, onDismiss = onDismiss)
        else DirectorySearch(onAdd = onAdd)

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // La vía manual no se esconde tras un menú: es la que salva a las emisoras que el directorio no
            // tiene, y quien viene a por ella necesita verla desde el primer momento.
            DialogTextButton(
                text = stringResource(
                    if (manual) Res.string.search_stations else Res.string.add_station_manually
                ),
                onClick = { manual = !manual }
            )
            DialogTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
        }
    }
}

/**
 * Buscador del directorio.
 *
 * Arranca enseñando las más escuchadas del país para que el diálogo no abra vacío, y busca con un debounce
 * mientras se escribe. La búsqueda **va acotada al país**: sin eso, "Radio 3" devuelve una emisora polaca y
 * "7FM" una libanesa — suenan perfectamente y no son las que se buscaban.
 */
@Composable
private fun DirectorySearch(onAdd: (List<RadioStation>) -> Unit) = Column(modifier = Modifier.fillMaxWidth()) {
    val (colorPalette, typography) = LocalAppearance.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<RadioBrowser.Station>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var added by remember { mutableStateOf(setOf<String>()) }

    val country = remember { java.util.Locale.getDefault().country.ifBlank { "ES" } }

    LaunchedEffect(query, attempt) {
        loading = true
        // Debounce: esto salta con cada tecla, y el directorio no necesita una petición por letra.
        if (query.isNotBlank()) delay(400)
        val found = withContext(Dispatchers.IO) {
            runCatching {
                if (query.isBlank()) RadioBrowser.topIn(country)
                else RadioBrowser.search(query, country)
            }
        }
        results = found.getOrDefault(emptyList())
        failed = found.isFailure
        loading = false
    }

    DialogField(
        value = query,
        onValueChange = { query = it },
        hint = stringResource(Res.string.search_stations)
    )
    Spacer(Modifier.height(8.dp))

    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 260.dp)) {
        if (results.isEmpty() && failed && !loading) LoadError(onRetry = { attempt++ })
        else if (results.isEmpty()) BasicText(
            text = if (loading) "…" else stringResource(Res.string.no_directory_results),
            style = typography.xxs.secondary.center.copy(color = colorPalette.textSecondary),
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
        ) else LazyColumn(modifier = Modifier.fillMaxWidth()) {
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
                        .padding(vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = station.name,
                            style = typography.xs.semiBold.copy(
                                color = if (isAdded) colorPalette.textDisabled else colorPalette.text
                            ),
                            maxLines = 1
                        )
                        BasicText(
                            text = listOfNotNull(
                                station.tags.split(',').firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                                station.codec.takeIf { it.isNotBlank() && it != "UNKNOWN" },
                                station.bitrate.takeIf { it > 0 }?.let { "${it}k" }
                            ).joinToString(" · "),
                            style = typography.xxs.secondary.copy(color = colorPalette.textSecondary),
                            maxLines = 1
                        )
                    }
                    if (isAdded) BasicText(
                        text = "✓",
                        style = typography.xs.semiBold.copy(color = colorPalette.accent)
                    )
                }
            }
        }
    }
}

/** Alta manual: para las emisoras que el directorio no tiene. */
@Composable
private fun ManualStationForm(
    onAdd: (List<RadioStation>) -> Unit,
    onDismiss: () -> Unit
) = Column(modifier = Modifier.fillMaxWidth()) {
    val (colorPalette, typography) = LocalAppearance.current
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var image by remember { mutableStateOf("") }
    var bulk by remember { mutableStateOf("") }

    val single = url.trim().startsWith("http", ignoreCase = true)
    val bulkStations = remember(bulk) {
        parseStationLines(bulk, RadioLibrary::newId, RadioLibrary::hostOf)
    }

    // Al pegar una URL se le pregunta a la emisora quién es: sus cabeceras ICY traen nombre y género.
    // Es INFORMATIVO, nunca un veto: si no responde se avisa y se deja añadir igual.
    var probe by remember { mutableStateOf<RadioMetadata.Probe?>(null) }
    LaunchedEffect(url) {
        probe = null
        val target = url.trim()
        if (!target.startsWith("http", ignoreCase = true)) return@LaunchedEffect
        delay(600)
        val result = withContext(Dispatchers.IO) { RadioMetadata.probe(target) }
        probe = result
        if (name.isBlank()) result.name?.let { name = it }
    }

    DialogField(value = url, onValueChange = { url = it }, hint = stringResource(Res.string.station_url))
    Spacer(Modifier.height(8.dp))
    DialogField(value = name, onValueChange = { name = it }, hint = stringResource(Res.string.station_name))
    Spacer(Modifier.height(8.dp))
    DialogField(value = image, onValueChange = { image = it }, hint = stringResource(Res.string.station_image))
    Spacer(Modifier.height(12.dp))
    DialogField(
        value = bulk,
        onValueChange = { bulk = it },
        hint = stringResource(Res.string.paste_many_urls),
        singleLine = false,
        minHeight = 72
    )

    if (bulkStations.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = stringResource(Res.string.format_stations_added, bulkStations.size.toString()),
            style = typography.xxs.secondary.copy(color = colorPalette.accent)
        )
    }

    probe?.takeIf { single && (!it.reachable || !it.isAudio) }?.let {
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = stringResource(Res.string.station_unreachable),
            style = typography.xxs.secondary.copy(color = colorPalette.red)
        )
    }

    Spacer(Modifier.height(12.dp))
    DialogTextButton(
        text = stringResource(Res.string.done),
        enabled = single || bulkStations.isNotEmpty(),
        primary = true,
        onClick = {
            onAdd(
                buildList {
                    if (single) add(
                        RadioStation(
                            id = RadioLibrary.newId(),
                            name = name.trim().ifEmpty { RadioLibrary.hostOf(url.trim()) },
                            streamUrl = url.trim(),
                            imageUrl = image.trim().ifEmpty { null },
                            tags = probe?.genre,
                            addedAt = System.currentTimeMillis()
                        )
                    )
                    addAll(bulkStations)
                }
            )
            onDismiss()
        }
    )
}

/** Edición de una emisora ya guardada: mismos campos, sin buscador ni pegado en bloque. */
@Composable
fun EditStationDialog(
    station: RadioStation,
    onDismiss: () -> Unit,
    onSave: (RadioStation) -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current
    var url by remember { mutableStateOf(station.streamUrl) }
    var name by remember { mutableStateOf(station.name) }
    var image by remember { mutableStateOf(station.imageUrl.orEmpty()) }

    DefaultDialog(onDismiss = onDismiss, modifier = modifier) {
        BasicText(
            text = stringResource(Res.string.edit_station),
            style = typography.s.semiBold.center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )
        DialogField(value = url, onValueChange = { url = it }, hint = stringResource(Res.string.station_url))
        Spacer(Modifier.height(8.dp))
        DialogField(value = name, onValueChange = { name = it }, hint = stringResource(Res.string.station_name))
        Spacer(Modifier.height(8.dp))
        DialogField(value = image, onValueChange = { image = it }, hint = stringResource(Res.string.station_image))

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DialogTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
            DialogTextButton(
                text = stringResource(Res.string.done),
                enabled = url.trim().startsWith("http", ignoreCase = true),
                primary = true,
                onClick = {
                    onSave(
                        station.copy(
                            name = name.trim().ifEmpty { RadioLibrary.hostOf(url.trim()) },
                            streamUrl = url.trim(),
                            imageUrl = image.trim().ifEmpty { null }
                        )
                    )
                }
            )
        }
    }
}
