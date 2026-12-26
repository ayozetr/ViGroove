package app.vigroove.android.service

import android.content.ComponentName
import android.content.ContentResolver
import android.content.ServiceConnection
import android.media.session.MediaSession
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.service.media.MediaBrowserService
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.models.Album
import app.vigroove.android.models.PlaylistPreview
import app.vigroove.android.models.Song
import app.vigroove.android.models.SongWithContentLength
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.preferences.OrderPreferences
import app.vigroove.android.utils.CoverArt
import app.vigroove.android.utils.asMediaItem
import app.vigroove.android.utils.forcePlayAtIndex
import app.vigroove.android.utils.forceSeekToNext
import app.vigroove.android.utils.forceSeekToPrevious
import app.vigroove.android.utils.intent
import app.vigroove.android.utils.thumbnail
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.utils.CallValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.stream.IntStream
import android.media.MediaDescription as BrowserMediaDescription
import android.media.browse.MediaBrowser.MediaItem as BrowserMediaItem

class PlayerMediaBrowserService : MediaBrowserService(), ServiceConnection {
    private val coroutineScope = CoroutineScope(Dispatchers.IO)
    private var lastSongs = emptyList<Song>()

    /**
     * Portadas en alta resolución ya resueltas, por id de tema. Vacío = todavía no se sabe.
     *
     * El navegador de Android Auto pintaba `thumbnailUrl.thumbnail(512)`, y `thumbnail()` **solo** sabe
     * agrandar los hosts `lh3`/`yt3`: las miniaturas de `i.ytimg` —las de los temas "Topic" de YT Music, que
     * son la mayoría— se quedaban tal cual, ~120 px, y en la pantalla del coche se veían pixeladas. El
     * reproductor y la notificación no tenían ese problema porque pasan por `CoverArt` (que cae a Deezer);
     * el navegador no lo hacía.
     *
     * No se puede resolver dentro de `onLoadChildren`: eso corre en el hilo del binder y Auto corta por
     * timeout. Así que la lista se manda YA con lo que haya, se resuelven las portadas en segundo plano y
     * `notifyChildrenChanged` hace que Auto vuelva a pedirla; la segunda vez sale de aquí, instantánea.
     */
    private val resolvedCovers = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Para no relanzar la resolución de la misma carpeta mientras ya está en marcha. */
    private val coversInFlight = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private var bound = false
    private var serviceBinder: PlayerService.Binder? = null

    private val callValidator by lazy {
        CallValidator(applicationContext, R.xml.allowed_media_browser_callers)
    }

    override fun onDestroy() {
        // Se restaura el callback propio de PlayerService antes de soltarlo: si no, el callback de Auto (que
        // no implementa Like/Loop/velocidad) se quedaba puesto y esas acciones dejaban de ir tras usar Auto.
        runCatching { serviceBinder?.restoreSessionCallback() }
        if (bound) unbindService(this)
        super.onDestroy()
    }

    /**
     * Se pide el binding YA, sin esperar a `onGetRoot`.
     *
     * El `sessionToken` sale de `PlayerService` y solo se puede fijar cuando el binding llega, que es
     * asíncrono. Bindeando en `onGetRoot` la carrera estaba perdida de salida: Android Auto pregunta y se
     * encuentra el servicio **sin token**, que es cuando la app no sale en la lista del coche. Bindeando en
     * `onCreate` se le da toda la ventana de arranque del servicio para llegar a tiempo.
     */
    override fun onCreate() {
        super.onCreate()
        bindService(intent<PlayerService>(), this, BIND_AUTO_CREATE)

        // El coche tiene que enterarse de los cambios en la lista de emisoras, y hay dos motivos:
        //
        //  1. La lista se carga del fichero en IO, así que Auto puede pedir la raíz ANTES de que esté
        //     lista y no ver la carpeta "Radio". Sin este aviso, no la vería en toda la sesión.
        //  2. Añadir o borrar una emisora desde el móvil con el coche conectado tiene que reflejarse allí.
        //
        // Se notifica la RAÍZ además de la carpeta porque la carpeta solo existe cuando hay emisoras: al
        // añadir la primera, lo que cambia es la raíz.
        coroutineScope.launch {
            RadioLibrary.stations
                .map { it.size }
                .distinctUntilChanged()
                .drop(1) // el valor inicial ya se sirve en la primera consulta; avisar de él sería en balde
                .collect {
                    runCatching {
                        notifyChildrenChanged(MediaId.ROOT.id)
                        notifyChildrenChanged(MediaId.RADIO.id)
                    }
                }
        }
    }

    override fun onServiceConnected(className: ComponentName, service: IBinder) {
        if (service !is PlayerService.Binder) return
        bound = true
        serviceBinder = service
        // `sessionToken` solo admite asignación una vez: repetirla lanza IllegalStateException y se llevaría
        // el servicio por delante justo al conectar el coche (esto puede reentrar si el proceso del player
        // muere y se vuelve a bindear).
        if (sessionToken == null) sessionToken = service.mediaSession.sessionToken
        service.mediaSession.setCallback(SessionCallback(service))
        // Si Auto ya había pedido la raíz mientras no había token, esto le hace volver a preguntar.
        runCatching { notifyChildrenChanged(MediaId.ROOT.id) }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        runCatching { serviceBinder?.restoreSessionCallback() }
        serviceBinder = null
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ) = if (callValidator.canCall(clientPackageName, clientUid)) {
        // El binding se pide en `onCreate`; aquí solo se reintenta si aún no está (el proceso del player
        // pudo morir por ahorro de batería, que en Funtouch pasa constantemente).
        if (!bound) bindService(intent<PlayerService>(), this, BIND_AUTO_CREATE)
        BrowserRoot(
            MediaId.ROOT.id,
            Bundle().apply { putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1) }
        )
    } else null

    /**
     * Carga una carpeta del navegador de Auto.
     *
     * `detach()` + corrutina, y NO `runBlocking`: esto entra por el hilo del binder, y bloquearlo mientras
     * Room resuelve tres consultas es cómo se gana un ANR — que en Android Auto se lleva por delante el
     * servicio entero, con lo que la reproducción para y al volver arranca desde la primera canción.
     */
    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<BrowserMediaItem>>
    ) {
        result.detach()
        coroutineScope.launch { loadChildren(parentId, result) }
    }

    private suspend fun loadChildren(
        parentId: String,
        result: Result<MutableList<BrowserMediaItem>>
    ) {
        result.sendResult(
            when (MediaId(parentId)) {
                MediaId.ROOT -> mutableListOf(
                    songsBrowserMediaItem,
                    playlistsBrowserMediaItem,
                    albumsBrowserMediaItem
                ).apply {
                    // La carpeta de radio solo aparece si hay emisoras: una carpeta vacía en el coche es
                    // un callejón sin salida, y ahí no se puede añadir ninguna.
                    if (RadioLibrary.stations.value.isNotEmpty()) add(radioBrowserMediaItem)
                }

                MediaId.SONGS ->
                    Database
                        .songsByPlayTimeDesc(limit = 30)
                        .first()
                        .also { lastSongs = it }
                        .also { resolveCoversInBackground(parentId, it) }
                        .map { it.asBrowserMediaItem }
                        .toMutableList()
                        .apply {
                            if (isNotEmpty()) add(0, shuffleBrowserMediaItem)
                        }

                MediaId.PLAYLISTS ->
                    Database
                        .playlistPreviewsByDateAddedDesc()
                        .first()
                        .map { it.asBrowserMediaItem }
                        .toMutableList()
                        .apply {
                            add(0, favoritesBrowserMediaItem)
                            add(1, offlineBrowserMediaItem)
                            add(2, topBrowserMediaItem)
                            add(3, localBrowserMediaItem)
                        }

                MediaId.ALBUMS ->
                    Database
                        .albumsByRowIdDesc()
                        .first()
                        .map { it.asBrowserMediaItem }
                        .toMutableList()

                // Las emisoras salen de la lista en memoria, no de Room: no hay consulta que esperar, así
                // que la carpeta abre al instante en el coche.
                MediaId.RADIO ->
                    RadioLibrary.stations.value
                        .map { it.asBrowserMediaItem }
                        .toMutableList()

                else -> mutableListOf()
            }
        )
    }

    private fun uriFor(@DrawableRes id: Int) = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(resources.getResourcePackageName(id))
        .appendPath(resources.getResourceTypeName(id))
        .appendPath(resources.getResourceEntryName(id))
        .build()

    private val shuffleBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.SHUFFLE.id)
                .setTitle(getString(R.string.shuffle))
                .setIconUri(uriFor(R.drawable.shuffle))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val radioBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.RADIO.id)
                .setTitle(getString(R.string.radio))
                .setIconUri(uriFor(R.drawable.radio))
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    /**
     * Una emisora en el navegador del coche.
     *
     * El id de navegación lleva el **UUID** de la emisora, no su URL: `onPlayFromMediaId` parte el id por
     * `/` y una URL está llena de barras, así que el reparto saldría mal a la primera.
     */
    private val RadioStation.asBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId((MediaId.RADIO / id).id)
                .setTitle(name)
                .setSubtitle(tags)
                .setIconUri(imageUrl?.toUri())
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val songsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.SONGS.id)
                .setTitle(getString(R.string.songs))
                .setIconUri(uriFor(R.drawable.musical_notes))
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val playlistsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.PLAYLISTS.id)
                .setTitle(getString(R.string.playlists))
                .setIconUri(uriFor(R.drawable.playlist))
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val albumsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.ALBUMS.id)
                .setTitle(getString(R.string.albums))
                .setIconUri(uriFor(R.drawable.disc))
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val favoritesBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.FAVORITES.id)
                .setTitle(getString(R.string.favorites))
                .setIconUri(uriFor(R.drawable.heart))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val offlineBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.OFFLINE.id)
                .setTitle(getString(R.string.offline))
                .setIconUri(uriFor(R.drawable.airplane))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val topBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.TOP.id)
                .setTitle(
                    getString(
                        R.string.format_my_top_playlist,
                        DataPreferences.topListLength.toString()
                    )
                )
                .setIconUri(uriFor(R.drawable.trending))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val localBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.LOCAL.id)
                .setTitle(getString(R.string.local))
                .setIconUri(uriFor(R.drawable.download))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val Song.asBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId((MediaId.SONGS / id).id)
                .setTitle(title)
                .setSubtitle(artistsText)
                // La hi-res ya resuelta si la hay (ver [resolvedCovers]); si aún no, la propia agrandada.
                // `thumbnail()` solo sabe agrandar `lh3`/`yt3`, así que para todo lo demás esto es la cruda
                // hasta que la resolución de fondo termine y Auto vuelva a pedir la lista.
                .setIconUri((resolvedCovers[id] ?: thumbnailUrl.thumbnail(512))?.toUri())
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    /**
     * Resuelve en segundo plano las portadas que falten y avisa a Auto para que repinte la carpeta.
     *
     * Solo pide las que no estén ya resueltas, y solo avisa si de verdad cambió alguna: un
     * `notifyChildrenChanged` en balde haría que Auto recargara la lista en bucle.
     */
    private fun resolveCoversInBackground(parentId: String, songs: List<Song>) {
        // `containsKey` explícito: con un ConcurrentHashMap, `in` resuelve a `containsValue`.
        val pending = songs.filter { !resolvedCovers.containsKey(it.id) }
        if (pending.isEmpty() || !coversInFlight.add(parentId)) return

        coroutineScope.launch {
            try {
                var changed = false
                pending.forEach { song ->
                    val album = runCatching { Database.albumOfSong(song.id) }.getOrNull()
                    val resolved = runCatching {
                        CoverArt.resolve(
                            artworkUri = song.thumbnailUrl,
                            artist = song.artistsText,
                            title = song.title,
                            size = 512,
                            albumTitle = album?.title,
                            albumArtist = album?.authorsText ?: song.artistsText,
                            allowRemoteLookup = song.thumbnailUrl?.startsWith("http") == true
                        )
                    }.getOrNull()
                    // Solo se guarda lo resuelto: un fallo de red deja el tema fuera del mapa, así que la
                    // próxima vez que se abra la carpeta se vuelve a intentar en lugar de quedarse con la
                    // miniatura pequeña para siempre.
                    if (resolved != null && resolvedCovers.put(song.id, resolved) != resolved) changed = true
                }
                if (changed) notifyChildrenChanged(parentId)
            } finally {
                coversInFlight.remove(parentId)
            }
        }
    }

    private val PlaylistPreview.asBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId((MediaId.PLAYLISTS / playlist.id.toString()).id)
                .setTitle(playlist.name)
                .setSubtitle(
                    resources.getQuantityString(
                        R.plurals.song_count_plural,
                        songCount,
                        songCount
                    )
                )
                .setIconUri(uriFor(R.drawable.playlist))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private val Album.asBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId((MediaId.ALBUMS / id).id)
                .setTitle(title)
                .setSubtitle(authorsText)
                .setIconUri(thumbnailUrl?.toUri())
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private inner class SessionCallback(
        private val binder: PlayerService.Binder
    ) : MediaSession.Callback() {
        override fun onPlay() = binder.player.play()
        override fun onPause() = binder.player.pause()
        // Los skip/seek van en runCatching: onSkipToQueueItem con un índice fuera de rango lanza
        // IllegalSeekPositionException, que aquí (desde el hilo de Auto) tumbaría la reproducción.
        override fun onSkipToPrevious() { runCatching { binder.player.forceSeekToPrevious() } }
        override fun onSkipToNext() { runCatching { binder.player.forceSeekToNext() } }
        override fun onSeekTo(pos: Long) { runCatching { binder.player.seekTo(pos) } }
        override fun onSkipToQueueItem(id: Long) { runCatching { binder.player.seekToDefaultPosition(id.toInt()) } }
        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            if (query.isNullOrBlank()) return
            binder.playFromSearch(query)
        }

        @Suppress("CyclomaticComplexMethod")
        @OptIn(UnstableApi::class)
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            val data = mediaId?.split('/') ?: return
            var index = 0

            // Radio: va por su lado porque una emisora NO es un `Song` (el resto del `when` acaba en
            // `map(Song::asMediaItem)`). Se pone la lista entera en la cola para que "siguiente" en el
            // volante salte de emisora en emisora, que es lo que se espera conduciendo.
            if (data.getOrNull(0)?.let { MediaId(it) } == MediaId.RADIO) {
                val stations = RadioLibrary.stations.value
                val stationIndex = data.getOrNull(1)?.let { id -> stations.indexOfFirst { it.id == id } }
                    ?.takeIf { it >= 0 } ?: 0
                if (stations.isEmpty()) return
                val items = stations.map { it.asMediaItem() }
                coroutineScope.launch(Dispatchers.Main) {
                    binder.player.forcePlayAtIndex(items, stationIndex)
                }
                return
            }

            coroutineScope.launch {
                val mediaItems = when (data.getOrNull(0)?.let { MediaId(it) }) {
                    MediaId.SHUFFLE -> lastSongs

                    MediaId.SONGS -> data.getOrNull(1)?.let { songId ->
                        index = lastSongs.indexOfFirst { it.id == songId }
                        lastSongs
                    }

                    MediaId.FAVORITES ->
                        Database
                            .favorites()
                            .first()
                            .shuffled()

                    MediaId.OFFLINE ->
                        Database
                            .songsWithContentLength()
                            .first()
                            .filter { binder.isCached(it) }
                            .map(SongWithContentLength::song)
                            .shuffled()

                    MediaId.TOP -> {
                        val duration = DataPreferences.topListPeriod.duration
                        val length = DataPreferences.topListLength

                        val flow = if (duration != null) Database.trending(
                            limit = length,
                            period = duration.inWholeMilliseconds
                        ) else Database
                            .songsByPlayTimeDesc(limit = length)
                            .distinctUntilChanged()
                            .cancellable()

                        flow.first()
                    }

                    MediaId.LOCAL ->
                        Database
                            .songs(
                                sortBy = OrderPreferences.localSongSortBy,
                                sortOrder = OrderPreferences.localSongSortOrder,
                                isLocal = true
                            )
                            .map { songs -> songs.filter { it.durationText != "0:00" } }
                            .first()

                    MediaId.PLAYLISTS ->
                        data
                            .getOrNull(1)
                            ?.toLongOrNull()
                            ?.let(Database::playlistWithSongs)
                            ?.first()
                            ?.songs
                            ?.shuffled()

                    MediaId.ALBUMS ->
                        data
                            .getOrNull(1)
                            ?.let(Database::albumSongs)
                            ?.first()

                    else -> emptyList()
                }?.map(Song::asMediaItem) ?: return@launch

                withContext(Dispatchers.Main) {
                    binder.player.forcePlayAtIndex(
                        items = mediaItems,
                        index = index.coerceIn(0, mediaItems.size)
                    )
                }
            }
        }
    }

    @JvmInline
    private value class MediaId(val id: String) : CharSequence by id {
        companion object {
            val ROOT = MediaId("root")
            val SONGS = MediaId("songs")
            val PLAYLISTS = MediaId("playlists")
            val ALBUMS = MediaId("albums")

            val FAVORITES = MediaId("favorites")
            val OFFLINE = MediaId("offline")
            val TOP = MediaId("top")
            val LOCAL = MediaId("local")
            val RADIO = MediaId("radio")
            val SHUFFLE = MediaId("shuffle")
        }

        operator fun div(other: String) = MediaId("$id/$other")
        override fun chars(): IntStream = id.chars()
        override fun codePoints(): IntStream = id.codePoints()
    }
}
