package app.vigroove.android.ui.screens.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.models.Song
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.preferences.OrderPreferences
import app.vigroove.android.service.LOCAL_KEY_PREFIX
import app.vigroove.android.transaction
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.screens.Route
import app.vigroove.android.utils.AudioMediaCursor
import app.vigroove.android.utils.hasPermission
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.mountedVolumes
import app.vigroove.android.utils.staleLocalSongs
import app.vigroove.core.data.VoiceNotes
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.isAtLeastAndroid13
import app.vigroove.core.ui.utils.isCompositionLaunched
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val permission = if (isAtLeastAndroid13) Manifest.permission.READ_MEDIA_AUDIO
else Manifest.permission.READ_EXTERNAL_STORAGE

@Route
@Composable
fun HomeLocalSongs(onSearchClick: () -> Unit) = with(OrderPreferences) {
    val context = LocalContext.current
    val (_, typography) = LocalAppearance.current

    var hasPermission by remember(isCompositionLaunched()) {
        mutableStateOf(context.applicationContext.hasPermission(permission))
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { hasPermission = it }
    )

    LaunchedEffect(hasPermission) {
        if (hasPermission) context.applicationContext
            .musicFilesAsFlow()
            // El permiso se puede revocar con la pestaña abierta, y entonces la consulta lanza.
            .catch { it.printStackTrace() }
            .collect()
    }

    if (hasPermission) HomeSongs(
        onSearchClick = onSearchClick,
        songProvider = {
            Database.songs(
                sortBy = localSongSortBy,
                sortOrder = localSongSortOrder,
                isLocal = true
            ).map { songs -> songs.filter { it.durationText != "0:00" } }
        },
        sortBy = localSongSortBy,
        setSortBy = { localSongSortBy = it },
        sortOrder = localSongSortOrder,
        setSortOrder = { localSongSortOrder = it },
        title = stringResource(R.string.local)
    ) else {
        LaunchedEffect(Unit) { launcher.launch(permission) }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BasicText(
                text = stringResource(R.string.media_permission_declined),
                modifier = Modifier.fillMaxWidth(0.75f),
                style = typography.m.medium
            )
            Spacer(modifier = Modifier.height(12.dp))
            SecondaryTextButton(
                text = stringResource(R.string.open_settings),
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                    )
                }
            )
        }
    }
}

/**
 * Escanea MediaStore y vuelca lo que encuentra en la BD mientras alguien la recoja: al salir de la pestaña se
 * para, en vez de quedarse sondeando con la actividad retenida.
 */
private fun Context.musicFilesAsFlow(): Flow<List<Song>> = flow {
    var version: String? = null

    while (currentCoroutineContext().isActive) {
        val newVersion = MediaStore.getVersion(applicationContext)

        if (version != newVersion) {
            version = newVersion

            AudioMediaCursor.query(contentResolver) {
                buildList {
                    while (next()) {
                        // `IS_MUSIC` no basta para las notas de voz: MediaStore marca como música los
                        // `.opus` de WhatsApp en cuanto indexa su carpeta, y aparecían en la pestaña Local
                        // mezclados con los discos. Se filtran por NOMBRE (`PTT-…`, `AUD-…`), que es lo que
                        // de verdad los distingue — el formato no, `.opus` es música legítima. Ver [VoiceNotes].
                        if (!isMusic || duration == 0 || VoiceNotes.isVoiceNote(name)) continue
                        add(
                            Song(
                                id = "$LOCAL_KEY_PREFIX$id",
                                title = name,
                                artistsText = artist,
                                durationText = duration.milliseconds.toComponents { minutes, seconds, _ ->
                                    "$minutes:${seconds.toString().padStart(2, '0')}"
                                },
                                thumbnailUrl = albumUri.toString()
                            )
                        )
                    }
                }
            }?.let { emit(it) }
        }
        delay(5.seconds)
    }
}.distinctUntilChanged()
    .onEach { songs ->
        transaction { songs.forEach(Database::insert) }
        pruneStaleLocalSongs(songs, mounted = mountedVolumes)
    }
    .flowOn(Dispatchers.IO)

/**
 * Borra de la BD los temas locales que MediaStore ya no devuelve.
 *
 * Hace falta porque insertar es lo único que se hacía: lo que entró una vez se quedaba para siempre, así que
 * las notas de voz ya indexadas seguirían en la pestaña Local aunque ahora se filtren al leer — y lo mismo
 * pasaba con cualquier fichero borrado del teléfono.
 *
 * Se conservan los que tengan "me gusta", playlist o historial (ver `prunableLocalSongIds`) y no se borra
 * nada si falta un volumen (ver [staleLocalSongs]).
 */
private fun pruneStaleLocalSongs(songs: List<Song>, mounted: Set<String>) {
    val known = DataPreferences.knownMediaVolumes
    if (songs.isNotEmpty() && !known.containsAll(mounted)) DataPreferences.knownMediaVolumes = known + mounted

    transaction {
        runCatching {
            staleLocalSongs(
                candidates = Database.prunableLocalSongIds(),
                found = songs.mapTo(HashSet()) { it.id },
                known = known,
                mounted = mounted
            ).forEach(Database::deleteSongById)
        }
    }
}
