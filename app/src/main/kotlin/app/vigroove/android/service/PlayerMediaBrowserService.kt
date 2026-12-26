package app.vigroove.android.service

import android.content.ComponentName
import android.content.ContentResolver
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.service.media.MediaBrowserService
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.models.Album
import app.vigroove.android.models.PlaylistPreview
import app.vigroove.android.models.Song
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.utils.CoverArt
import app.vigroove.android.utils.intent
import app.vigroove.android.utils.thumbnail
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.utils.CallValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.media.MediaDescription as BrowserMediaDescription
import android.media.browse.MediaBrowser.MediaItem as BrowserMediaItem

class PlayerMediaBrowserService : MediaBrowserService(), ServiceConnection {
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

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

    private val callValidator by lazy {
        CallValidator(applicationContext, R.xml.allowed_media_browser_callers)
    }

    override fun onDestroy() {
        // Sin esto, el seguimiento de las emisoras retenía el servicio de cada conexión con el coche.
        coroutineScope.cancel()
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
        bound = bindService(intent<PlayerService>(), this, BIND_AUTO_CREATE)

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
        // `sessionToken` solo admite asignación una vez: repetirla lanza IllegalStateException y se llevaría
        // el servicio por delante justo al conectar el coche (esto puede reentrar si el proceso del player
        // muere y se vuelve a bindear).
        if (sessionToken == null) sessionToken = service.mediaSession.sessionToken
        // Si Auto ya había pedido la raíz mientras no había token, esto le hace volver a preguntar.
        runCatching { notifyChildrenChanged(MediaId.ROOT.id) }
    }

    override fun onServiceDisconnected(name: ComponentName) = Unit

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ) = if (callValidator.canCall(clientPackageName, clientUid)) {
        // El binding se pide en `onCreate`; aquí solo se reintenta si aún no está (el proceso del player
        // pudo morir por ahorro de batería, que en Funtouch pasa constantemente).
        if (!bound) bound = bindService(intent<PlayerService>(), this, BIND_AUTO_CREATE)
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
        coroutineScope.launch {
            // Una consulta que falla da una carpeta vacía: sin respuesta, el coche se queda cargando.
            val children = runCatching { loadChildren(parentId) }
                .onFailure { it.printStackTrace() }
                .getOrDefault(mutableListOf())
            result.sendResult(children)
        }
    }

    private suspend fun loadChildren(parentId: String): MutableList<BrowserMediaItem> =
        when (MediaId(parentId)) {
            MediaId.ROOT -> mutableListOf(
                songsBrowserMediaItem,
                playlistsBrowserMediaItem,
                albumsBrowserMediaItem
            ).apply {
                // Si es el coche quien arranca la app, las emisoras guardadas pueden estar todavía leyéndose.
                RadioLibrary.awaitLoaded()
                // La carpeta de radio solo aparece si hay emisoras: una carpeta vacía en el coche es
                // un callejón sin salida, y ahí no se puede añadir ninguna.
                if (RadioLibrary.stations.value.isNotEmpty()) add(radioBrowserMediaItem)
            }

            MediaId.SONGS ->
                Database
                    .songsByPlayTimeDesc(limit = BROWSER_SONG_LIMIT)
                    .first()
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
            MediaId.RADIO -> {
                RadioLibrary.awaitLoaded()
                RadioLibrary.stations.value
                    .map { it.asBrowserMediaItem }
                    .toMutableList()
            }

            else -> mutableListOf()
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
}
