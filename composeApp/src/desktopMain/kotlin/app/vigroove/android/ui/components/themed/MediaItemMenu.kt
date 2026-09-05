package app.vigroove.android.ui.components.themed

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.add_to_blacklist
import app.vigroove.composeapp.generated.resources.add_to_playlist
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.chevron_forward
import app.vigroove.composeapp.generated.resources.disc
import app.vigroove.composeapp.generated.resources.enqueue
import app.vigroove.composeapp.generated.resources.enter_playlist_name_prompt
import app.vigroove.composeapp.generated.resources.format_time_left
import app.vigroove.composeapp.generated.resources.go_to_album
import app.vigroove.composeapp.generated.resources.heart
import app.vigroove.composeapp.generated.resources.heart_outline
import app.vigroove.composeapp.generated.resources.like
import app.vigroove.composeapp.generated.resources.new_playlist
import app.vigroove.composeapp.generated.resources.person
import app.vigroove.composeapp.generated.resources.play_next
import app.vigroove.composeapp.generated.resources.play_skip_forward
import app.vigroove.composeapp.generated.resources.playback_speed
import app.vigroove.composeapp.generated.resources.playlist
import app.vigroove.composeapp.generated.resources.radio
import app.vigroove.composeapp.generated.resources.remove_circle_outline
import app.vigroove.composeapp.generated.resources.remove_from_blacklist
import app.vigroove.composeapp.generated.resources.sleep_timer
import app.vigroove.composeapp.generated.resources.song_count_plural
import app.vigroove.composeapp.generated.resources.speed
import app.vigroove.composeapp.generated.resources.start_radio
import app.vigroove.composeapp.generated.resources.time
import app.vigroove.core.data.enums.PlaylistSortBy
import app.vigroove.core.data.enums.SortOrder
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.Database
import app.vigroove.nav.Destination
import app.vigroove.nav.LocalNavigator
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.toPlayableItem
import app.vigroove.player.toSong
import app.vigroove.providers.innertube.Innertube
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Menú contextual (clic derecho) para una canción de resultados de Innertube.
 * Equivalente de escritorio de `NonQueuedMediaItemMenu` del original.
 */
@Composable
fun NonQueuedMediaItemMenu(
    song: Innertube.SongItem,
    onDismiss: () -> Unit
) {
    val controller = LocalPlayerController.current
    val navigator = LocalNavigator.current

    val videoId = song.info?.endpoint?.videoId
    val likedAt by remember(videoId) {
        videoId?.let { Database.likedAt(it) } ?: flowOf<Long?>(null)
    }.collectAsState(initial = null)

    val playable = remember(song) { song.toPlayableItem() }
    val songRow = remember(playable) { playable?.toSong() }

    PlaylistAwareMenu(songToAdd = songRow, onDismiss = onDismiss) { openPlaylists ->
        if (controller != null && playable != null) {
            MenuEntry(
                icon = Res.drawable.play_skip_forward,
                text = stringResource(Res.string.play_next),
                onClick = {
                    controller.addNext(playable)
                    onDismiss()
                }
            )

            MenuEntry(
                icon = Res.drawable.enqueue,
                text = stringResource(Res.string.enqueue),
                onClick = {
                    controller.enqueue(playable)
                    onDismiss()
                }
            )

            MenuEntry(
                icon = Res.drawable.radio,
                text = stringResource(Res.string.start_radio),
                onClick = {
                    controller.startRadio(playable)
                    onDismiss()
                }
            )
        }

        song.album?.endpoint?.browseId?.let { albumId ->
            MenuEntry(
                icon = Res.drawable.disc,
                text = stringResource(Res.string.go_to_album),
                onClick = {
                    navigator.push(Destination.Album(albumId))
                    onDismiss()
                }
            )
        }

        song.authors?.firstOrNull { it.endpoint?.browseId != null }?.endpoint?.browseId?.let { artistId ->
            MenuEntry(
                icon = Res.drawable.person,
                text = "Go to artist",
                onClick = {
                    navigator.push(Destination.Artist(artistId))
                    onDismiss()
                }
            )
        }

        AddToPlaylistEntry(openPlaylists)

        if (videoId != null && playable != null) {
            val liked = likedAt != null
            MenuEntry(
                icon = if (liked) Res.drawable.heart else Res.drawable.heart_outline,
                text = if (liked) "Unlike" else stringResource(Res.string.like),
                onClick = {
                    // Se pasa el tema entero, no el id: si aún no está en la BD hay que poder crearlo.
                    Database.like(playable.toSong(), if (liked) null else System.currentTimeMillis())
                    onDismiss()
                }
            )
        }
    }
}

/**
 * Menú contextual (clic derecho) para un [PlayableItem] genérico (biblioteca local / cola):
 * reproducir siguiente, encolar, ir a álbum/artista (si se conocen), añadir a playlist y me gusta.
 *
 * [onShowSleepTimer] y [onShowSpeedDialog] son **opcionales a propósito**: solo los pasa el reproductor.
 * En una lista no pintan nada (poner un temporizador desde el clic derecho de un tema cualquiera no tiene
 * sentido), y `null` hace que la entrada no exista. Es el patrón del original (`onShowSleepTimer`).
 */
@Composable
fun MediaItemMenu(
    item: PlayableItem,
    onDismiss: () -> Unit,
    onShowSleepTimer: (() -> Unit)? = null,
    onShowSpeedDialog: (() -> Unit)? = null
) {
    val controller = LocalPlayerController.current
    val navigator = LocalNavigator.current
    val likedAt by remember(item.id) { Database.likedAt(item.id) }.collectAsState(initial = null)

    // "Ir a álbum/artista": usa los ids del propio item (búsqueda/YT) o, para la biblioteca, los
    // enlaces guardados en la BD al reproducir el tema.
    var albumId by remember(item.id) { mutableStateOf(item.albumId) }
    var artistId by remember(item.id) { mutableStateOf(item.artistId) }
    LaunchedEffect(item.id) {
        if (albumId == null) albumId = Database.songAlbumInfo(item.id)?.id
        if (artistId == null) artistId = Database.songArtistInfo(item.id).firstOrNull { it.id.isNotBlank() }?.id
    }

    val songRow = remember(item) { item.toSong() }

    PlaylistAwareMenu(songToAdd = songRow, onDismiss = onDismiss) { openPlaylists ->
        if (controller != null) {
            MenuEntry(
                icon = Res.drawable.play_skip_forward,
                text = stringResource(Res.string.play_next),
                onClick = { controller.addNext(item); onDismiss() }
            )
            MenuEntry(
                icon = Res.drawable.enqueue,
                text = stringResource(Res.string.enqueue),
                onClick = { controller.enqueue(item); onDismiss() }
            )
            MenuEntry(
                icon = Res.drawable.radio,
                text = stringResource(Res.string.start_radio),
                onClick = { controller.startRadio(item); onDismiss() }
            )
        }

        albumId?.let { id ->
            MenuEntry(
                icon = Res.drawable.disc,
                text = stringResource(Res.string.go_to_album),
                onClick = { navigator.push(Destination.Album(id)); onDismiss() }
            )
        }

        artistId?.let { id ->
            MenuEntry(
                icon = Res.drawable.person,
                text = "Go to artist",
                onClick = { navigator.push(Destination.Artist(id)); onDismiss() }
            )
        }

        AddToPlaylistEntry(openPlaylists)

        val liked = likedAt != null
        MenuEntry(
            icon = if (liked) Res.drawable.heart else Res.drawable.heart_outline,
            text = if (liked) "Unlike" else stringResource(Res.string.like),
            onClick = {
                Database.like(item.toSong(), if (liked) null else System.currentTimeMillis())
                onDismiss()
            }
        )

        // "Ocultar": marca `Song.blacklisted`, la columna que existía sin ninguna forma de activarla.
        // Saca el tema de las sugerencias (Quick Picks), no de la biblioteca.
        val hidden by remember(item.id) { Database.blacklisted(item.id) }.collectAsState(initial = false)
        MenuEntry(
            icon = Res.drawable.remove_circle_outline,
            text = stringResource(
                if (hidden) Res.string.remove_from_blacklist else Res.string.add_to_blacklist
            ),
            onClick = {
                Database.toggleBlacklist(item.toSong())
                onDismiss()
            }
        )

        // Solo desde el reproductor (ver KDoc).
        onShowSleepTimer?.let { show ->
            val millisLeft by (controller?.sleepTimerMillisLeft ?: flowOf(null)).collectAsState(initial = null)
            MenuEntry(
                icon = Res.drawable.time,
                text = stringResource(Res.string.sleep_timer),
                // "23m 4s left", como el original (que lo pinta en una insignia; aquí, de texto secundario).
                secondaryText = millisLeft?.let {
                    stringResource(Res.string.format_time_left, formatSleepTimer(it))
                },
                onClick = { onDismiss(); show() }
            )
        }

        onShowSpeedDialog?.let { show ->
            val speed = app.vigroove.desktop.data.PlayerPreferences.speed
            MenuEntry(
                icon = Res.drawable.speed,
                text = stringResource(Res.string.playback_speed),
                secondaryText = if (speed == 1f) null else "%.2f×".format(speed),
                onClick = { onDismiss(); show() }
            )
        }
    }
}

/** "1h 23m" / "23m 4s" / "45s" — cuenta atrás del temporizador en el propio menú. */
private fun formatSleepTimer(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

/** Entrada "Añadir a playlist" con chevron; abre el sub-menú de selección de playlist. */
@Composable
private fun AddToPlaylistEntry(openPlaylists: (() -> Unit)?) {
    val (colorPalette) = LocalAppearance.current
    openPlaylists?.let { open ->
        MenuEntry(
            icon = Res.drawable.playlist,
            text = stringResource(Res.string.add_to_playlist),
            onClick = open,
            trailingContent = {
                Image(
                    painter = painterResource(Res.drawable.chevron_forward),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                    modifier = Modifier.size(16.dp)
                )
            }
        )
    }
}

/**
 * Envuelve un menú para permitir el flujo "Añadir a playlist": alterna entre el menú principal
 * ([content], que recibe una lambda para abrir el selector) y el sub-menú de selección de playlist.
 */
@Composable
private fun PlaylistAwareMenu(
    songToAdd: Song?,
    onDismiss: () -> Unit,
    /** Qué tema encabeza el menú. Normalmente el mismo de [songToAdd]; se separa por los que no se pueden
     *  añadir a una playlist pero sí tienen cabecera. */
    header: MenuHeaderData? = songToAdd?.let {
        MenuHeaderData(it.id, it.title, it.artistsText, it.thumbnailUrl)
    },
    content: @Composable ColumnScope.(openPlaylists: (() -> Unit)?) -> Unit
) {
    var viewingPlaylists by remember { mutableStateOf(false) }

    AnimatedContent(targetState = viewingPlaylists, label = "media-item-menu") { viewing ->
        if (viewing && songToAdd != null) {
            PlaylistPickerMenu(
                song = songToAdd,
                onDismiss = onDismiss,
                onBack = { viewingPlaylists = false }
            )
        } else {
            Menu {
                header?.let { MenuHeader(it) }
                content(if (songToAdd != null) ({ viewingPlaylists = true }) else null)
            }
        }
    }
}

/** Lo mínimo que necesita [MenuHeader]: no ata la cabecera ni a `Song` ni a `PlayableItem`. */
data class MenuHeaderData(
    val id: String,
    val title: String?,
    val artist: String?,
    val artworkUrl: String?
)

/**
 * Cabecera del menú: miniatura, título, artista y un corazón para dar/quitar "me gusta".
 *
 * Sin ella **no se sabe sobre qué tema se pulsó**. En una lista densa el menú tapa justo la fila que lo
 * abrió, así que "Quitar de la playlist" se decidía a ciegas — y con el clic derecho a un milímetro del
 * izquierdo, equivocarse de fila es lo normal, no la excepción.
 */
@Composable
private fun MenuHeader(data: MenuHeaderData) {
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val likedAt by remember(data.id) { Database.likedAt(data.id) }.collectAsState(initial = null)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        // El margen inferior va aquí y no en un `Spacer` aparte: la cabecera debe emitir UNA sola cosa,
        // que es lo que espera Compose de un componente que se inserta dentro de otro layout.
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
    ) {
        AsyncImage(
            model = data.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(Dimensions.thumbnails.song).clip(thumbnailShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = data.title.orEmpty(),
                style = typography.xs.semiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            data.artist?.takeIf { it.isNotBlank() }?.let {
                BasicText(
                    text = it,
                    style = typography.xxs.secondary.copy(color = colorPalette.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Image(
            painter = painterResource(
                if (likedAt == null) Res.drawable.heart_outline else Res.drawable.heart
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                if (likedAt == null) colorPalette.textSecondary else colorPalette.accent
            ),
            modifier = Modifier
                .clip(CircleShape)
                // Se construye un `Song` con lo que la cabecera ya tiene: `toggleLike` lo necesita
                // entero por si el tema todavía no estaba en la biblioteca y hay que insertarlo.
                .clickable {
                    Database.toggleLike(
                        Song(
                            id = data.id,
                            title = data.title.orEmpty(),
                            artistsText = data.artist,
                            durationText = null,
                            thumbnailUrl = data.artworkUrl
                        )
                    )
                }
                .padding(8.dp)
                .size(18.dp)
        )
    }
}

/** Sub-menú: botón "volver", "Nueva playlist" y la lista de playlists locales a las que añadir. */
@Composable
private fun PlaylistPickerMenu(
    song: Song,
    onDismiss: () -> Unit,
    onBack: () -> Unit
) {
    val (colorPalette) = LocalAppearance.current
    val previews by remember {
        Database.playlistPreviews(PlaylistSortBy.DateAdded, SortOrder.Descending)
    }.collectAsState(initial = emptyList())

    var creating by remember { mutableStateOf(false) }
    if (creating) TextFieldDialog(
        hintText = stringResource(Res.string.enter_playlist_name_prompt),
        onDismiss = { creating = false },
        onAccept = { name ->
            onDismiss()
            Database.addToNewPlaylist(song, name)
        }
    )

    Menu {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
        ) {
            HeaderIconButton(
                icon = Res.drawable.chevron_back,
                color = colorPalette.text,
                onClick = onBack
            )
            SecondaryTextButton(
                text = stringResource(Res.string.new_playlist),
                onClick = { creating = true },
                alternative = true
            )
        }

        previews.forEach { preview ->
            MenuEntry(
                icon = Res.drawable.playlist,
                text = preview.playlist.name,
                secondaryText = pluralStringResource(
                    Res.plurals.song_count_plural,
                    preview.songCount,
                    preview.songCount
                ),
                onClick = {
                    onDismiss()
                    Database.addToPlaylist(song, preview.playlist.id, preview.songCount)
                }
            )
        }
    }
}

