package app.vigroove.android.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.utils.center
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.models.Playlist
import app.vigroove.android.models.SongPlaylistMap
import app.vigroove.android.transaction
import app.vigroove.android.utils.asMediaItem
import app.vigroove.musicimport.ImportInfo
import app.vigroove.musicimport.MusicImport
import app.vigroove.musicimport.PlaylistImporter
import app.vigroove.providers.innertube.Innertube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/** Búsquedas simultáneas contra YouTube Music: acelera sin machacar el servicio. */
private const val MATCH_CONCURRENCY = 4

private sealed interface ImportState {
    data object Input : ImportState
    data object Resolving : ImportState
    data class Matching(val done: Int, val total: Int, val name: String) : ImportState
    data class Review(val info: ImportInfo, val tracks: List<PlaylistImporter.MatchedTrack>) : ImportState
    data class Failed(val message: String) : ImportState
}

/**
 * Importa una playlist/álbum de **Spotify o Deezer** a una playlist local.
 *
 * De la plataforma de origen solo se leen los **metadatos** (título, artista, duración); cada tema se
 * empareja luego con su equivalente en YouTube Music, que es de donde ViGroove reproduce. Como el
 * emparejado es difuso, antes de guardar se muestra una **revisión** con los dudosos y los no encontrados.
 */
@Composable
fun ImportPlaylistDialog(onDismiss: () -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    var state by remember { mutableStateOf<ImportState>(ImportState.Input) }
    var url by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf<String?>(null) }

    // Resolver + emparejar. Se dispara al enviar la URL.
    LaunchedEffect(submitted) {
        val target = submitted ?: return@LaunchedEffect
        state = ImportState.Resolving
        val info = try {
            withContext(Dispatchers.IO) { MusicImport.resolve(target) }
        } catch (e: Throwable) {
            state = ImportState.Failed(e.message ?: context.getString(R.string.import_error_link))
            return@LaunchedEffect
        }
        if (info.tracks.isEmpty()) {
            state = ImportState.Failed(context.getString(R.string.import_error_empty))
            return@LaunchedEffect
        }
        state = ImportState.Matching(0, info.tracks.size, info.name)
        val done = AtomicInteger(0)
        val matched = withContext(Dispatchers.IO) {
            val gate = Semaphore(MATCH_CONCURRENCY)
            coroutineScope {
                info.tracks.map { track ->
                    async {
                        val result = gate.withPermit { PlaylistImporter.match(track) }
                        val n = done.incrementAndGet()
                        withContext(Dispatchers.Main) {
                            state = ImportState.Matching(n, info.tracks.size, info.name)
                        }
                        result
                    }
                }.awaitAll()
            }
        }
        state = ImportState.Review(info, matched)
    }

    DefaultDialog(onDismiss = onDismiss, horizontalPadding = 16.dp) {
        when (val s = state) {
            is ImportState.Input -> {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) { delay(300); focusRequester.requestFocus() }

                BasicText(
                    text = stringResource(R.string.import_title),
                    style = typography.s.semiBold.center,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                BasicText(
                    text = stringResource(R.string.import_subtitle),
                    style = typography.xxs.secondary.center,
                    modifier = Modifier.width(320.dp).padding(bottom = 12.dp)
                )
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorPalette.background0, 6.dp.roundedShape)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (url.isEmpty()) BasicText(
                        text = "https://open.spotify.com/playlist/…",
                        style = typography.xs.semiBold.copy(color = colorPalette.textDisabled),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    BasicTextField(
                        value = url,
                        onValueChange = { url = it },
                        textStyle = typography.xs.semiBold,
                        singleLine = true,
                        cursorBrush = SolidColor(colorPalette.text),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                    )
                }
                Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
                    DialogTextButton(text = stringResource(R.string.cancel), onClick = onDismiss)
                    DialogTextButton(
                        text = stringResource(R.string.import_action),
                        primary = true,
                        enabled = MusicImport.isSupported(url.trim()),
                        onClick = { submitted = url.trim() }
                    )
                }
            }

            is ImportState.Resolving -> Progress(
                stringResource(R.string.import_reading), null, typography, colorPalette.textDisabled
            )

            is ImportState.Matching -> Progress(
                text = stringResource(R.string.import_matching, s.done, s.total),
                subtitle = s.name,
                typography = typography,
                dim = colorPalette.textDisabled
            )

            is ImportState.Failed -> {
                BasicText(text = stringResource(R.string.import_failed), style = typography.s.semiBold.center)
                BasicText(
                    text = s.message,
                    style = typography.xxs.secondary.center,
                    modifier = Modifier.width(320.dp).padding(top = 8.dp, bottom = 12.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogTextButton(text = stringResource(R.string.import_close), onClick = onDismiss)
                    DialogTextButton(text = stringResource(R.string.import_try_again), primary = true, onClick = {
                        submitted = null
                        state = ImportState.Input
                    })
                }
            }

            is ImportState.Review -> ReviewList(
                info = s.info,
                tracks = s.tracks,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun Progress(
    text: String,
    subtitle: String?,
    typography: app.vigroove.core.ui.Typography,
    dim: androidx.compose.ui.graphics.Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(320.dp).padding(vertical = 16.dp)
    ) {
        BasicText(text = text, style = typography.xs.semiBold.center)
        subtitle?.let {
            BasicText(
                text = it,
                style = typography.xxs.semiBold.center.copy(color = dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/** Revisión: qué encontró para cada tema, con los dudosos y los no encontrados marcados. Se puede corregir. */
@Composable
private fun ColumnScope.ReviewList(
    info: ImportInfo,
    tracks: List<PlaylistImporter.MatchedTrack>,
    onDismiss: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    // Correcciones del usuario: índice → tema elegido (o `null` = excluir del guardado).
    val overrides = remember { mutableStateMapOf<Int, Innertube.SongItem?>() }
    fun songAt(i: Int) = if (overrides.containsKey(i)) overrides[i] else tracks[i].song
    // Tema que se está corrigiendo ahora mismo (null = mostrando la lista).
    var editing by remember { mutableStateOf<Int?>(null) }

    editing?.let { index ->
        TrackPicker(
            track = tracks[index],
            selected = songAt(index),
            onPick = { overrides[index] = it; editing = null },
            onBack = { editing = null }
        )
        return
    }

    val indices = tracks.indices.toList()

    /**
     * Índices que emparejan con un vídeo que YA usa un tema anterior de esta misma importación.
     *
     * **No se guardarán, y no es un fallo:** `SongPlaylistMap` tiene `primaryKeys = [songId, playlistId]`,
     * o sea que un tema solo cabe UNA vez por playlist, y su `@Insert` es `OnConflictStrategy.IGNORE`.
     * Pasa de verdad: las recopilaciones listan el mismo tema dos veces (dos ediciones distintas en el
     * origen que son la misma grabación), y las dos caen en el mismo vídeo de YouTube.
     *
     * Se calcula aquí porque el diálogo prometía "67" y la playlist acababa con 60: la base de datos ya
     * hacía lo correcto —descartar el repetido—, pero **en silencio**, así que el número era mentira.
     * Antes de tocar el esquema (que no tiene migraciones), lo que hay que arreglar es la promesa.
     */
    val duplicates = remember(tracks, overrides.toMap()) {
        val seen = mutableSetOf<String>()
        indices.filter { i ->
            val id = songAt(i)?.info?.endpoint?.videoId
            id != null && !seen.add(id)   // `add` devuelve false si ya estaba
        }.toSet()
    }

    val found = indices.count { songAt(it) != null && it !in duplicates }
    val doubtful = indices.count {
        songAt(it) != null && it !in duplicates && !overrides.containsKey(it) && tracks[it].lowConfidence
    }
    val missing = indices.count { songAt(it) == null }

    BasicText(text = info.name, style = typography.s.semiBold.center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    BasicText(
        text = buildString {
            append(context.getString(R.string.import_summary_matched, found, tracks.size))
            if (doubtful > 0) append(" · " + context.getString(R.string.import_summary_check, doubtful))
            if (duplicates.isNotEmpty()) append(" · " + context.getString(R.string.import_summary_repeated, duplicates.size))
            if (missing > 0) append(" · " + context.getString(R.string.import_summary_skipped, missing))
        },
        style = typography.xxs.secondary.center,
        modifier = Modifier.padding(top = 4.dp)
    )
    BasicText(
        text = stringResource(R.string.import_pick_hint),
        style = typography.xxs.center.copy(color = colorPalette.textDisabled),
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
    )
    if (info.truncated) BasicText(
        text = stringResource(R.string.import_truncated, tracks.size),
        style = typography.xxs.center.copy(color = colorPalette.accent),
        modifier = Modifier.width(360.dp).padding(bottom = 8.dp)
    )

    LazyColumn(
        modifier = Modifier.width(380.dp).weight(weight = 1f, fill = false),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(indices) { i ->
            val t = tracks[i]
            val song = songAt(i)
            val edited = overrides.containsKey(i)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorPalette.background0, 4.dp.roundedShape)
                    .clickable { editing = i }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                BasicText(
                    text = "${t.source.title} — ${t.source.artists}",
                    style = typography.xxs.semiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    text = when {
                        // Un fallo de búsqueda NO es "este tema no existe": se dice cuál fue, porque la
                        // solución (reimportar) es distinta y el usuario no puede adivinarla.
                        song == null && t.error != null -> context.getString(R.string.import_row_search_failed, t.error)
                        song == null -> context.getString(R.string.import_row_skipped)
                        // La playlist de origen trae este tema dos veces. Se dice, en vez de guardarlo y
                        // que el número no cuadre luego.
                        i in duplicates -> context.getString(R.string.import_row_duplicate)
                        else -> "${if (edited) "✎" else if (t.lowConfidence) "⚠" else "→"} " +
                            "${song.info?.name} — ${song.authors?.joinToString(", ") { it.name.orEmpty() }}"
                    },
                    style = typography.xxs.copy(
                        color = when {
                            song == null || i in duplicates -> colorPalette.textDisabled
                            edited -> colorPalette.text
                            t.lowConfidence -> colorPalette.accent
                            else -> colorPalette.textSecondary
                        }
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        DialogTextButton(text = stringResource(R.string.cancel), onClick = onDismiss)
        DialogTextButton(
            text = if (found > 0) stringResource(R.string.import_save_count, found) else stringResource(R.string.import_save),
            primary = true,
            enabled = found > 0,
            onClick = {
                // Los repetidos se quitan AQUÍ, no se dejan para que los ignore la base de datos: así lo
                // que se guarda es exactamente lo que dice el botón, y `position` en `SongPlaylistMap`
                // queda correlativo en vez de con huecos donde cayó cada duplicado.
                // Solo temas con videoId: `asMediaItem` hace `videoId!!`, así que uno nulo (raro, pero posible)
                // reventaría dentro de la transacción con un NPE.
                val chosen = indices.mapNotNull { i ->
                    if (i in duplicates) null else songAt(i)?.takeIf { it.info?.endpoint?.videoId != null }
                }
                // `transaction {}` corre en el executor de escritura de Room (fuera del hilo de UI). El
                // `runCatching` evita que un insert que falle tumbe la app en ese hilo (el diálogo ya se cerró).
                transaction {
                    runCatching {
                        val playlistId = Database.insert(Playlist(name = info.name, thumbnail = info.coverUrl))
                        chosen.forEachIndexed { position, songItem ->
                            val mediaItem = songItem.asMediaItem
                            Database.insert(mediaItem)
                            Database.insert(SongPlaylistMap(mediaItem.mediaId, playlistId, position))
                        }
                    }
                }
                onDismiss()
            }
        )
    }
}

/** Elegir a mano el match de un tema entre los candidatos encontrados (o excluirlo). */
@Composable
private fun ColumnScope.TrackPicker(
    track: PlaylistImporter.MatchedTrack,
    selected: Innertube.SongItem?,
    onPick: (Innertube.SongItem?) -> Unit,
    onBack: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current

    BasicText(
        text = track.source.title,
        style = typography.s.semiBold.center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    BasicText(
        text = track.source.artists,
        style = typography.xxs.secondary.center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
    )

    // Dos causas MUY distintas que antes decían lo mismo: que la búsqueda se fuera al garete y que
    // YouTube no tenga el tema. La primera se arregla reintentando; la segunda no.
    if (track.candidates.isEmpty()) BasicText(
        text = track.error?.let { context.getString(R.string.import_search_failed, it) }
            ?: context.getString(R.string.import_no_candidates),
        style = typography.xxs.secondary.center,
        modifier = Modifier.width(360.dp).padding(vertical = 12.dp)
    ) else LazyColumn(
        modifier = Modifier.width(380.dp).weight(weight = 1f, fill = false),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(track.candidates) { cand ->
            val isSelected = cand.info?.endpoint?.videoId != null &&
                cand.info?.endpoint?.videoId == selected?.info?.endpoint?.videoId
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) colorPalette.background2 else colorPalette.background0,
                        4.dp.roundedShape
                    )
                    .clickable { onPick(cand) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                BasicText(
                    text = "${if (isSelected) "● " else ""}${cand.info?.name}",
                    style = typography.xxs.semiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    text = listOfNotNull(
                        cand.authors?.joinToString(", ") { it.name.orEmpty() }?.takeIf { it.isNotBlank() },
                        cand.album?.name,
                        cand.durationText
                    ).joinToString(" · "),
                    style = typography.xxs.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        DialogTextButton(text = stringResource(R.string.import_back), onClick = onBack)
        DialogTextButton(text = stringResource(R.string.import_skip), onClick = { onPick(null) })
    }
}
