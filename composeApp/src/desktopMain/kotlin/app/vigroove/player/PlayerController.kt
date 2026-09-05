package app.vigroove.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.vigroove.providers.innertube.Innertube
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Modelo de reproducción común de la UI (sustituye a `MediaItem` de Media3). */
data class PlayableItem(
    val id: String,
    val title: String?,
    val artist: String?,
    val artworkUrl: String?,
    val durationText: String?,
    val explicit: Boolean = false,
    // browseIds de YouTube (cuando se conocen) para "Ir al álbum/artista" y para persistir asociaciones.
    val albumId: String? = null,
    val artistId: String? = null
)

enum class RepeatMode { OFF, ONE, ALL }

/**
 * Abstracción de reproducción usada por la UI de escritorio.
 * En desktop la implementa [VlcjPlayerController] (libVLC + yt-dlp).
 * (En Android se envolvería el ExoPlayer existente — fuera del alcance de este target.)
 */
interface PlayerController {
    val currentItem: StateFlow<PlayableItem?>
    val queue: StateFlow<List<PlayableItem>>
    val currentIndex: StateFlow<Int>
    val isPlaying: StateFlow<Boolean>
    val positionMs: StateFlow<Long>
    val durationMs: StateFlow<Long>
    val repeatMode: StateFlow<RepeatMode>
    val error: StateFlow<Throwable?>
    val isLoadingRadio: StateFlow<Boolean>

    /** Milisegundos que quedan de temporizador de apagado, o `null` si no hay ninguno activo. */
    val sleepTimerMillisLeft: StateFlow<Long?>

    fun play()
    fun pause()
    fun playPause()
    fun seekTo(ms: Long)
    fun next()
    fun previous()
    fun setRepeatMode(mode: RepeatMode)
    fun shuffleQueue()
    fun forcePlay(item: PlayableItem)
    fun forcePlayAtIndex(items: List<PlayableItem>, index: Int)
    /** Inicia una "radio": reproduce [seed] al instante y encola temas relacionados (autoplay). */
    fun startRadio(seed: PlayableItem)
    fun addNext(item: PlayableItem)
    fun enqueue(item: PlayableItem)
    fun removeAt(index: Int)
    fun moveItem(from: Int, to: Int)
    fun seekToItem(index: Int)

    /** Pausa la reproducción dentro de [millis]. Reemplaza a un temporizador anterior si lo hubiera. */
    fun startSleepTimer(millis: Long)
    fun cancelSleepTimer()

    /** Velocidad de reproducción (1f = normal). libVLC mantiene el tono al cambiarla. */
    fun setSpeed(speed: Float)

    fun release()
}

val LocalPlayerController = staticCompositionLocalOf<PlayerController?> { null }

/**
 * `(id del tema actual, si está sonando)` — equivalente de escritorio de `playingSong(binder)` del
 * original (`utils/PlayerState.kt`). Lo usan las listas para resaltar la fila que suena:
 * `isPlaying = playing && currentId == song.id`.
 *
 * Como en el original, el resalte **se apaga al pausar** (de ahí el `playing &&` en el llamador).
 */
@Composable
fun playingSong(
    controller: PlayerController? = LocalPlayerController.current
): Pair<String?, Boolean> {
    val currentItem by remember(controller) {
        controller?.currentItem ?: MutableStateFlow(null)
    }.collectAsState()
    val playing by remember(controller) {
        controller?.isPlaying ?: MutableStateFlow(false)
    }.collectAsState()

    return currentItem?.id to playing
}

/**
 * Convierte una fila [Song] de Room en el [PlayableItem] que consume la UI.
 *
 * Vivía copiada como `private` en tres pantallas (Home, Búsqueda y Playlist local) — la misma función tres
 * veces. Aquí, junto a su inversa [toSong], y disponible para el resto.
 */
fun app.vigroove.core.database.models.Song.toPlayable() = PlayableItem(
    id = id,
    title = title,
    artist = artistsText,
    artworkUrl = thumbnailUrl,
    durationText = durationText,
    explicit = explicit
)

/** Convierte un [PlayableItem] de la UI en la entidad [Song] de Room (para persistirlo: like, playlists…). */
fun PlayableItem.toSong() = app.vigroove.core.database.models.Song(
    id = id,
    title = title.orEmpty(),
    artistsText = artist,
    durationText = durationText,
    thumbnailUrl = artworkUrl,
    explicit = explicit
)

/** Mapea un resultado de innertube a un item reproducible. `null` si no hay videoId. */
fun Innertube.SongItem.toPlayableItem(): PlayableItem? {
    val videoId = info?.endpoint?.videoId ?: return null
    return PlayableItem(
        id = videoId,
        title = info?.name,
        artist = authors?.joinToString("") { it.name.orEmpty() },
        // Pide la carátula a alta resolución (reescribe la URL de Google); Coil la reduce en listas/mini-player.
        artworkUrl = thumbnail?.size(1200) ?: thumbnail?.url,
        durationText = durationText,
        explicit = explicit,
        albumId = album?.endpoint?.browseId,
        artistId = authors?.firstOrNull { it.endpoint?.browseId != null }?.endpoint?.browseId
    )
}
