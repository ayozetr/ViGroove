package app.vigroove.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.DefaultDialog
import app.vigroove.android.ui.components.themed.DialogTextButton
import app.vigroove.android.ui.components.themed.Menu
import app.vigroove.android.ui.components.themed.MenuEntry
import app.vigroove.android.ui.components.themed.TextFieldDialog
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.cancel
import app.vigroove.composeapp.generated.resources.download
import app.vigroove.composeapp.generated.resources.edit_lyrics
import app.vigroove.composeapp.generated.resources.globe
import app.vigroove.composeapp.generated.resources.pencil
import app.vigroove.composeapp.generated.resources.pick_from_lrclib
import app.vigroove.composeapp.generated.resources.refetch_lyrics
import app.vigroove.composeapp.generated.resources.search_lyrics_online
import app.vigroove.composeapp.generated.resources.set
import app.vigroove.composeapp.generated.resources.set_lyrics_start_offset
import app.vigroove.composeapp.generated.resources.set_lyrics_start_offset_description
import app.vigroove.composeapp.generated.resources.show_synchronized_lyrics
import app.vigroove.composeapp.generated.resources.show_unsynchronized_lyrics
import app.vigroove.composeapp.generated.resources.sync
import app.vigroove.composeapp.generated.resources.text
import app.vigroove.composeapp.generated.resources.time
import app.vigroove.core.database.models.Lyrics
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.PlayerPreferences
import app.vigroove.providers.lrclib.LrcLib
import app.vigroove.providers.lrclib.LrcParser
import app.vigroove.providers.lrclib.toLrcFile
import app.vigroove.providers.lrclib.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import app.vigroove.android.utils.openInBrowser

/**
 * Menú ⋯ de la letra. Port del menú del original (`ui/screens/player/Lyrics.kt`), con sus 6 acciones:
 * alternar sincronizada/plana, editar, buscar online, re-descargar, elegir de LRCLIB y ajustar el offset.
 *
 * Las que no aplican al tema se ocultan (p.ej. "ver sincronizada" si solo hay letra plana), como allí.
 */
@Composable
fun LyricsMenu(
    control: LyricsControl,
    onDismiss: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var offsetting by remember { mutableStateOf(false) }

    if (editing) EditLyricsDialog(control = control, onDismiss = { editing = false; onDismiss() })
    if (picking) PickFromLrcLibDialog(control = control, onDismiss = { picking = false; onDismiss() })
    if (offsetting) OffsetDialog(control = control, onDismiss = { offsetting = false; onDismiss() })

    if (editing || picking || offsetting) return

    Menu {
        val showSynced = PlayerPreferences.isShowingSynchronizedLyrics
        // Solo tiene sentido alternar si existen las DOS versiones.
        if (control.hasSynced && control.hasPlain) MenuEntry(
            icon = Res.drawable.text,
            text = stringResource(
                if (showSynced) Res.string.show_unsynchronized_lyrics else Res.string.show_synchronized_lyrics
            ),
            onClick = {
                PlayerPreferences.isShowingSynchronizedLyrics = !showSynced
                onDismiss()
            }
        )

        MenuEntry(
            icon = Res.drawable.pencil,
            text = stringResource(Res.string.edit_lyrics),
            onClick = { editing = true }
        )

        MenuEntry(
            icon = Res.drawable.globe,
            text = stringResource(Res.string.search_lyrics_online),
            onClick = {
                val query = java.net.URLEncoder.encode("${control.artist} ${control.title} lyrics", "UTF-8")
                openInBrowser("https://duckduckgo.com/?q=$query")
                onDismiss()
            }
        )

        MenuEntry(
            icon = Res.drawable.download,
            text = stringResource(Res.string.refetch_lyrics),
            onClick = { control.onRedownload(); onDismiss() }
        )

        MenuEntry(
            icon = Res.drawable.sync,
            text = stringResource(Res.string.pick_from_lrclib),
            onClick = { picking = true }
        )

        if (control.hasSynced) MenuEntry(
            icon = Res.drawable.time,
            text = stringResource(Res.string.set_lyrics_start_offset),
            secondaryText = stringResource(Res.string.set_lyrics_start_offset_description),
            onClick = { offsetting = true }
        )
    }
}

/** Editar a mano la letra del tema. Se guarda en la columna que toque según parsee o no como LRC. */
@Composable
private fun EditLyricsDialog(control: LyricsControl, onDismiss: () -> Unit) {
    TextFieldDialog(
        hintText = stringResource(Res.string.edit_lyrics),
        initialTextInput = control.currentText.orEmpty(),
        singleLine = false,
        maxLines = 12,
        isTextInputValid = { true }, // una letra vacía es válida: es como se borra
        onDismiss = onDismiss,
        onAccept = { text ->
            val isSynced = LrcLibHelpers.isSynced(text)
            Database.upsertLyrics(
                Lyrics(
                    songId = control.songId,
                    fixed = if (isSynced) null else text,
                    synced = if (isSynced) text else null,
                    startTime = control.startTime
                )
            )
            control.onReloadFromDb()
            onDismiss()
        }
    )
}

/**
 * Desfase de la letra sincronizada, en milisegundos. Positivo = la letra va por delante del audio y hay
 * que retrasarla. Útil cuando el LRC está sincronizado contra otra edición del tema.
 */
@Composable
private fun OffsetDialog(control: LyricsControl, onDismiss: () -> Unit) {
    val (_, typography) = LocalAppearance.current
    var offset by remember { mutableIntStateOf(control.startTime.toInt()) }

    DefaultDialog(onDismiss = onDismiss) {
        BasicText(
            text = stringResource(Res.string.set_lyrics_start_offset),
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        )
        BasicText(
            text = "${offset} ms",
            style = typography.xs.semiBold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        ) {
            listOf(-1000, -100, +100, +1000).forEach { delta ->
                DialogTextButton(
                    text = if (delta > 0) "+$delta" else "$delta",
                    onClick = { offset += delta }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            DialogTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
            DialogTextButton(
                text = stringResource(Res.string.set),
                primary = true,
                onClick = {
                    Database.upsertLyrics(
                        Lyrics(
                            songId = control.songId,
                            fixed = if (control.hasPlain) control.currentText else null,
                            synced = if (control.hasSynced) control.currentText else null,
                            startTime = offset.toLong()
                        )
                    )
                    control.onReloadFromDb()
                    onDismiss()
                }
            )
        }
    }
}

/** Lista los candidatos de LRCLIB para el tema y deja elegir a mano el que encaje. */
@Composable
private fun PickFromLrcLibDialog(control: LyricsControl, onDismiss: () -> Unit) {
    val (colorPalette, typography) = LocalAppearance.current
    var tracks by remember { mutableStateOf<List<Track>?>(null) }

    LaunchedEffect(control.songId) {
        tracks = withContext(Dispatchers.IO) {
            runCatching {
                LrcLib.lyrics(query = "${control.artist} ${control.title}", synced = true)?.getOrNull()
            }.getOrNull().orEmpty()
        }
    }

    DefaultDialog(onDismiss = onDismiss) {
        BasicText(
            text = stringResource(Res.string.pick_from_lrclib),
            style = typography.s.semiBold,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        )

        when (val list = tracks) {
            null -> BasicText(text = "…", style = typography.xs.secondary, modifier = Modifier.padding(16.dp))
            else -> if (list.isEmpty()) BasicText(
                text = "No results",
                style = typography.xs.secondary,
                modifier = Modifier.padding(16.dp)
            ) else LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(items = list, key = Track::id) { track ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val text = track.syncedLyrics ?: track.plainLyrics
                                if (text != null) {
                                    val isSynced = track.syncedLyrics != null
                                    Database.upsertLyrics(
                                        Lyrics(
                                            songId = control.songId,
                                            fixed = if (isSynced) null else text,
                                            synced = if (isSynced) text else null,
                                            startTime = control.startTime
                                        )
                                    )
                                    control.onReloadFromDb()
                                }
                                onDismiss()
                            }
                            .padding(horizontal = 24.dp, vertical = 8.dp)
                    ) {
                        BasicText(text = track.trackName, style = typography.xs.semiBold)
                        BasicText(
                            text = "${track.artistName} · ${track.duration.toInt() / 60}:" +
                                "%02d".format(track.duration.toInt() % 60),
                            style = typography.xxs.secondary
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            DialogTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
        }
    }
}

private object LrcLibHelpers {
    /** Una letra es "sincronizada" si parsea como LRC con al menos una línea con marca de tiempo. */
    fun isSynced(text: String) = runCatching {
        LrcParser.parse(text)?.toLrcFile()?.lines?.isNotEmpty() == true
    }.getOrDefault(false)
}
