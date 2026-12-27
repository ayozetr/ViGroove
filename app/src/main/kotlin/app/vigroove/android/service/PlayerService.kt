package app.vigroove.android.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import android.text.format.DateUtils
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.car.app.connection.CarConnection
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat.startForegroundService
import androidx.core.content.IntentCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.Observer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import app.vigroove.android.Database
import app.vigroove.android.Dependencies
import app.vigroove.android.MainActivity
import app.vigroove.android.R
import app.vigroove.android.models.Event
import app.vigroove.android.models.Format
import app.vigroove.android.models.QueuedMediaItem
import app.vigroove.android.models.Song
import app.vigroove.android.models.SongWithContentLength
import app.vigroove.android.preferences.AppearancePreferences
import app.vigroove.android.preferences.DataPreferences
import app.vigroove.android.preferences.PlayerPreferences
import app.vigroove.android.query
import app.vigroove.android.transaction
import app.vigroove.android.utils.ActionReceiver
import app.vigroove.android.utils.ChunkedDataSourceFactory
import app.vigroove.android.utils.ConditionalCacheDataSourceFactory
import app.vigroove.android.utils.CoverArt
import app.vigroove.android.utils.GlyphInterface
import app.vigroove.android.utils.InvincibleService
import app.vigroove.android.utils.TimerJob
import app.vigroove.android.utils.YouTubeDLResponse
import app.vigroove.android.utils.YouTubeRadio
import app.vigroove.android.utils.activityPendingIntent
import app.vigroove.android.utils.asDataSource
import app.vigroove.android.utils.broadcastPendingIntent
import app.vigroove.android.utils.coverRequest
import app.vigroove.android.utils.defaultDataSource
import app.vigroove.android.utils.findCause
import app.vigroove.android.utils.findNextMediaItemById
import app.vigroove.android.utils.forcePlayAtIndex
import app.vigroove.android.utils.forcePlayFromBeginning
import app.vigroove.android.utils.forceSeekToNext
import app.vigroove.android.utils.forceSeekToPrevious
import app.vigroove.android.utils.get
import app.vigroove.android.utils.handleUnknownErrors
import app.vigroove.android.utils.intent
import app.vigroove.android.utils.mediaItems
import app.vigroove.android.utils.prepareAgain
import app.vigroove.android.utils.progress
import app.vigroove.android.utils.readOnlyWhen
import app.vigroove.android.utils.resume
import app.vigroove.android.utils.setPlaybackPitch
import app.vigroove.android.utils.shouldBePlaying
import app.vigroove.android.utils.timer
import app.vigroove.android.utils.toast
import app.vigroove.compose.preferences.SharedPreferencesProperty
import app.vigroove.core.data.RADIO_KEY_PREFIX
import app.vigroove.core.data.RadioStation
import app.vigroove.core.data.enums.ExoPlayerDiskCacheSize
import app.vigroove.core.data.isRadio
import app.vigroove.core.data.utils.UriCache
import app.vigroove.core.data.utils.fadeFactor
import app.vigroove.core.ui.isAtLeastAndroid10
import app.vigroove.core.ui.isAtLeastAndroid12
import app.vigroove.core.ui.isAtLeastAndroid13
import app.vigroove.core.ui.isAtLeastAndroid6
import app.vigroove.core.ui.isAtLeastAndroid8
import app.vigroove.core.ui.isAtLeastAndroid9
import app.vigroove.core.ui.utils.EqualizerIntentBundleAccessor
import app.vigroove.core.ui.utils.songBundle
import app.vigroove.core.ui.utils.streamVolumeFlow
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint
import app.vigroove.providers.innertube.models.bodies.PlayerBody
import app.vigroove.providers.innertube.requests.player
import app.vigroove.providers.radiobrowser.RadioBrowser
import app.vigroove.providers.sponsorblock.SponsorBlock
import app.vigroove.providers.sponsorblock.models.Action
import app.vigroove.providers.sponsorblock.models.Category
import app.vigroove.providers.sponsorblock.requests.segmentsByHash
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import android.os.Binder as AndroidBinder

const val LOCAL_KEY_PREFIX = "local:"
private const val TAG = "PlayerService"

@get:OptIn(UnstableApi::class)
val DataSpec.isLocal get() = key?.startsWith(LOCAL_KEY_PREFIX) == true

/**
 * ¿Es un directo de radio?
 *
 * Importa para la CACHÉ: un stream en directo no termina nunca, así que cachearlo es escribir en disco sin
 * parar audio que además nadie va a volver a oír. `shouldCache` solo excluía los ficheros locales, con lo
 * que las emisoras entraban de lleno.
 */
val DataSpec.isLiveRadio get() = key?.isRadio() == true

val MediaItem.isLocal get() = mediaId.startsWith(LOCAL_KEY_PREFIX)
val Song.isLocal get() = id.startsWith(LOCAL_KEY_PREFIX)

private const val LIKE_ACTION = "app.vigroove.android.LIKE"
private const val LOOP_ACTION = "app.vigroove.android.LOOP"

private const val SPONSORBLOCK_IDLE_DELAY = 500L

@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass", "TooManyFunctions") // intended in this class: it is a service
@OptIn(UnstableApi::class)
class PlayerService : InvincibleService(), Player.Listener, PlaybackStatsListener.Callback {
    private lateinit var mediaSession: MediaSession
    private lateinit var cache: Cache
    private lateinit var player: ExoPlayer

    private val defaultActions =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or
            PlaybackState.ACTION_PLAY_FROM_SEARCH

    private val stateBuilder
        get() = PlaybackState.Builder().setActions(
            defaultActions.let {
                if (isAtLeastAndroid12) it or PlaybackState.ACTION_SET_PLAYBACK_SPEED else it
            }
        ).apply {
            // Una emisora no está en `Song`: el corazón no haría nada.
            if (player.currentMediaItem?.mediaId?.isRadio() != true) addCustomAction(
                PlaybackState.CustomAction.Builder(
                    /* action = */
                    LIKE_ACTION,
                    /* name   = */
                    getString(R.string.like),
                    /* icon   = */
                    if (isLikedState.value) R.drawable.heart else R.drawable.heart_outline
                ).build()
            )
        }.addCustomAction(
            PlaybackState.CustomAction.Builder(
                /* action = */
                LOOP_ACTION,
                /* name   = */
                getString(R.string.queue_loop),
                /* icon   = */
                if (PlayerPreferences.trackLoopEnabled) R.drawable.repeat_on else R.drawable.repeat
            ).build()
        )

    private val playbackStateMutex = Mutex()
    private val metadataBuilder = MediaMetadata.Builder()

    private var timerJob: TimerJob? by mutableStateOf(null)
    private var radio: YouTubeRadio? = null
    private var radioFillJob: Job? = null

    private val mediaIdResolver = MediaIdResolver(isCached = { binder.isCached(it) })
    private var playRequestJob: Job? = null

    private var isRestoringQueue = false
    private var playAfterRestore = false

    /** Reintentos seguidos tras un corte; vuelve a cero en cuanto algo suena o vuelve la red. */
    private var recoveryAttempts = 0
    private var isRecovering = false
    private val recoveryRunnable = Runnable { recoverPlayback() }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post {
                recoveryAttempts = 0
                recoverPlayback()
            }
        }
    }

    /**
     * Lector de los metadatos ICY de la emisora en curso. Se crea perezosamente porque necesita
     * `coroutineScope`, y se libera en `onDestroy` con todo lo demás.
     */
    private val radioNowPlaying by lazy {
        RadioNowPlaying(
            scope = coroutineScope,
            // NO `player.isPlaying`: al reproductor solo se le puede preguntar desde su propio hilo, y el
            // sondeo vive en IO. Este flag lo escribe `onEvents`, que sí corre donde debe.
            isPlaying = { playingNow },
            onUpdate = ::applyRadioMetadata
        )
    }

    private lateinit var bitmapProvider: BitmapProvider

    private val coroutineScope = CoroutineScope(Dispatchers.IO + Job())

    /** Copia de `player.isPlaying` legible desde otros hilos. Ver [radioNowPlaying]. */
    @Volatile
    private var playingNow = false
    private var preferenceUpdaterJob: Job? = null
    private var volumeNormalizationJob: Job? = null
    private var fadeJob: Job? = null
    private var sponsorBlockJob: Job? = null

    override var isInvincibilityEnabled by mutableStateOf(false)

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var reverb: PresetReverb? = null

    private val binder = Binder()

    private var isNotificationStarted = false
    override val notificationId get() = ServiceNotifications.default.notificationId!!
    private val notificationActionReceiver = NotificationActionReceiver()

    private val mediaItemState = MutableStateFlow<MediaItem?>(null)
    private val isLikedState = mediaItemState
        .flatMapMerge { item ->
            item?.mediaId?.let {
                Database
                    .likedAt(it)
                    .distinctUntilChanged()
                    .cancellable()
            } ?: flowOf(null)
        }
        .map { it != null }
        .onEach {
            updateNotification()
        }
        .stateIn(
            scope = coroutineScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )

    private val glyphInterface by lazy { GlyphInterface(applicationContext) }

    private var poiTimestamp: Long? by mutableStateOf(null)

    override fun onBind(intent: Intent?): AndroidBinder {
        super.onBind(intent)
        return binder
    }

    @Suppress("CyclomaticComplexMethod")
    override fun onCreate() {
        super.onCreate()

        glyphInterface.tryInit()
        notificationActionReceiver.register()

        bitmapProvider = BitmapProvider(
            getBitmapSize = {
                (512 * resources.displayMetrics.density)
                    .roundToInt()
                    .coerceAtMost(AppearancePreferences.maxThumbnailSize)
            },
            getColor = { isSystemInDarkMode ->
                if (isSystemInDarkMode) Color.BLACK else Color.WHITE
            },
            context = this
        )

        // Empieza a seguir el estado de Android Auto (para etiquetar dónde suena cada evento de escucha).
        carConnection.type.observeForever(carObserver)

        coroutineScope.launch {
            // Un respiro para que antes se dibuje la pantalla.
            delay(WARM_UP_DELAY)
            Dependencies.warmUp()
            // El que se baje se usa la próxima vez que se abra la app: cambiarlo ahora podría cortar una carga.
            Dependencies.ytDlp.updateIfStale()
        }
        coroutineScope.launch {
            runCatching {
                val databaseProvider = createDatabaseProvider(applicationContext)
                Downloads.load(databaseProvider)
                Downloads.dropLost(databaseProvider, sharedCache(applicationContext))
            }.onFailure { it.printStackTrace() }
        }

        cache = sharedCache(this)
        player = ExoPlayer.Builder(this, createRendersFactory(), createMediaSourceFactory())
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(
                /* audioAttributes = */
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */
                PlayerPreferences.handleAudioFocus
            )
            .setUsePlatformDiagnostics(false)
            .build()
            .apply {
                skipSilenceEnabled = PlayerPreferences.skipSilence
                addListener(this@PlayerService)
                addAnalyticsListener(
                    PlaybackStatsListener(
                        /* keepHistory = */
                        false,
                        /* callback = */
                        this@PlayerService
                    )
                )
            }

        updateRepeatMode()
        maybeRestorePlayerQueue()

        mediaSession = MediaSession(baseContext, TAG).apply {
            setCallback(SessionCallback())
            setPlaybackState(stateBuilder.build())
            setSessionActivity(activityPendingIntent<MainActivity>())
            isActive = true
        }

        coroutineScope.launch {
            var first = true
            combine(mediaItemState, isLikedState) { mediaItem, _ ->
                // work around NPE in other processes
                if (first) {
                    first = false
                    return@combine
                }

                if (mediaItem == null) return@combine
                withContext(Dispatchers.Main) {
                    updatePlaybackState()
                    updateNotification()
                }
            }.collect()
        }

        maybeResumePlaybackWhenDeviceConnected()
        runCatching {
            getSystemService<ConnectivityManager>()?.registerDefaultNetworkCallback(networkCallback)
        }

        preferenceUpdaterJob = coroutineScope.launch {
            fun <T : Any> subscribe(
                prop: SharedPreferencesProperty<T>,
                callback: (T) -> Unit
            ) = launch { prop.stateFlow.collectLatest { handler.post { callback(it) } } }

            subscribe(AppearancePreferences.isShowingThumbnailInLockscreenProperty) {
                maybeShowSongCoverInLockScreen()
            }

            subscribe(PlayerPreferences.bassBoostLevelProperty) { maybeBassBoost() }
            subscribe(PlayerPreferences.bassBoostProperty) { maybeBassBoost() }
            subscribe(PlayerPreferences.reverbProperty) { maybeReverb() }
            subscribe(PlayerPreferences.isInvincibilityEnabledProperty) {
                this@PlayerService.isInvincibilityEnabled = it
            }
            subscribe(PlayerPreferences.pitchProperty) {
                player.setPlaybackPitch(it.coerceAtLeast(0.01f))
            }
            subscribe(PlayerPreferences.queueLoopEnabledProperty) { updateRepeatMode() }
            subscribe(PlayerPreferences.resumePlaybackWhenDeviceConnectedProperty) {
                maybeResumePlaybackWhenDeviceConnected()
            }
            subscribe(PlayerPreferences.skipSilenceProperty) { player.skipSilenceEnabled = it }
            subscribe(PlayerPreferences.speedProperty) {
                player.setPlaybackSpeed(it.coerceAtLeast(0.01f))
            }
            subscribe(PlayerPreferences.trackLoopEnabledProperty) {
                updateRepeatMode()
                updateNotification()
            }
            subscribe(PlayerPreferences.fadeSecondsProperty) { maybeFade() }
            subscribe(PlayerPreferences.volumeNormalizationBaseGainProperty) { maybeNormalizeVolume() }
            subscribe(PlayerPreferences.volumeNormalizationProperty) { maybeNormalizeVolume() }
            subscribe(PlayerPreferences.sponsorBlockEnabledProperty) { maybeSponsorBlock() }

            launch {
                val audioManager = getSystemService<AudioManager>()
                val stream = AudioManager.STREAM_MUSIC

                val min = when {
                    audioManager == null -> 0
                    isAtLeastAndroid9 -> audioManager.getStreamMinVolume(stream)
                    else -> 0
                }

                streamVolumeFlow(stream).collectLatest {
                    if (PlayerPreferences.stopOnMinimumVolume && it == min) handler.post(player::pause)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) handleMediaButton(intent)
        return super.onStartCommand(intent, flags, startId)
    }

    /** La tecla de "play" de unos cascos con la app cerrada: `MediaButtonReceiver` arranca el servicio con ella. */
    private fun handleMediaButton(intent: Intent) {
        // Arranca con `startForegroundService`, así que hay que pasar a primer plano SÍ o SÍ, aunque todavía no
        // haya cola que enseñar: si no, el sistema mata la app.
        if (isAtLeastAndroid8) {
            val content: NotificationCompat.Builder.() -> NotificationCompat.Builder = notification() ?: {
                setSmallIcon(R.drawable.app_icon).setContentTitle(getString(R.string.now_playing))
            }
            ServiceNotifications.default.startForeground(this, content)
        }

        IntentCompat
            .getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            ?.let { mediaSession.controller.dispatchMediaButtonEvent(it) }
    }

    private fun updateRepeatMode() {
        player.repeatMode = when {
            PlayerPreferences.trackLoopEnabled -> Player.REPEAT_MODE_ONE
            PlayerPreferences.queueLoopEnabled -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.shouldBePlaying || PlayerPreferences.stopWhenClosed) {
            broadcastPendingIntent<NotificationDismissReceiver>().send()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
        maybeSavePlayerQueue()

    // ---- Android Auto: etiqueta dónde suena cada evento (para el desglose por dispositivo del Grooveback) ----
    private val carConnection by lazy { CarConnection(this) }
    @Volatile private var isAndroidAuto = false
    private val carObserver = Observer<Int> { type ->
        isAndroidAuto = type == CarConnection.CONNECTION_TYPE_PROJECTION
    }

    /** Dónde suena esto ahora mismo: "Android Auto" en el coche, o "Android · <modelo>" en el teléfono. */
    private fun currentDevice(): String =
        if (isAndroidAuto) "Android Auto" else "Android · ${Build.MODEL}"

    /**
     * Limpieza al destruir el servicio.
     *
     * **Cada paso va en su propio `runCatching`.** Antes todo colgaba de uno solo, así que el primero que
     * fallara se llevaba por delante TODO lo que venía detrás: la sesión de media sin liberar, los tres
     * efectos nativos vivos, el `AudioDeviceCallback` reteniendo el servicio y el scope de corrutinas sin
     * cancelar. Y no es un fallo hipotético: `unregisterReceiver` lanza
     * `IllegalArgumentException` si el receiver no llegó a registrarse, que es justo lo que pasa cuando el
     * sistema crea y mata el servicio a destiempo — el pan de cada día en un Funtouch.
     */
    override fun onDestroy() {
        runCatching { carConnection.type.removeObserver(carObserver) }
        runCatching { maybeSavePlayerQueue() }
        runCatching { handler.removeCallbacks(recoveryRunnable) }
        runCatching { getSystemService<ConnectivityManager>()?.unregisterNetworkCallback(networkCallback) }

        runCatching { player.removeListener(this) }
        runCatching { player.stop() }
        runCatching { player.release() }

        runCatching { unregisterReceiver(notificationActionReceiver) }
        runCatching { PlayerWidget.onPlayerGone(this) }

        runCatching { mediaSession.isActive = false }
        runCatching { mediaSession.release() }

        // Se liberan los TRES efectos nativos (no solo loudnessEnhancer) y se desregistra el
        // AudioDeviceCallback, que si no retiene al servicio (fuga) tras destruirse.
        runCatching { loudnessEnhancer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { reverb?.release() }
        runCatching { audioDeviceCallback?.let { cb -> audioManager?.unregisterAudioDeviceCallback(cb) } }
        runCatching { preferenceUpdaterJob?.cancel() }
        runCatching { radioNowPlaying.release() }

        runCatching { coroutineScope.cancel() }
        runCatching { glyphInterface.close() }

        super.onDestroy()
    }

    override fun shouldBeInvincible() = !player.shouldBePlaying

    override fun onConfigurationChanged(newConfig: Configuration) {
        handler.post {
            if (!bitmapProvider.setDefaultBitmap() || player.currentMediaItem == null) return@post
            maybeShowSongCoverInLockScreen()
            updateNotification()
        }

        super.onConfigurationChanged(newConfig)
    }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats
    ) {
        val totalPlayTimeMs = playbackStats.totalPlayTimeMs
        if (totalPlayTimeMs < 5000) return

        val mediaItem = eventTime.timeline[eventTime.windowIndex].mediaItem

        // Las RADIOS no se registran: no hay fila `Song` que incrementar y, sobre todo, una emisora puesta
        // dos horas de fondo arrasaría "Mi top" frente a canciones de tres minutos. Su sitio es su pestaña.
        if (mediaItem.mediaId.isRadio()) return

        if (!DataPreferences.pausePlaytime) {
            query {
                runCatching {
                    Database.incrementTotalPlayTimeMs(mediaItem.mediaId, totalPlayTimeMs)
                }
            }
        }

        // Se registra el Event desde 5 s (arriba): esta tabla alimenta el **historial** y las
        // recomendaciones/trending, que NO deben perder las escuchas cortas. El umbral de "escucha real"
        // (20 s) para el recuento del Grooveback se aplica en las queries `stats*` (filtran `playTime`), no aquí.
        if (!DataPreferences.pauseHistory) {
            query {
                runCatching {
                    Database.insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = System.currentTimeMillis(),
                            playTime = totalPlayTimeMs,
                            device = currentDevice()
                        )
                    )
                }
            }
        }
    }

    /**
     * Vuelca en el `MediaItem` en curso lo que la emisora dice que está sonando.
     *
     * Se hace con `replaceMediaItem` y **no** tocando la sesión a mano porque así lo ve TODO de una vez:
     * la notificación, el reproductor, la cola y Android Auto leen del `MediaItem`, y publicarlo por
     * separado en cada sitio acabaría con unos actualizados y otros no.
     *
     * No corta el audio: solo cambia `mediaMetadata`. La URI, el `customCacheKey` y el resto de la
     * `localConfiguration` se dejan intactos, que es la condición con la que ExoPlayer actualiza el
     * `MediaSource` en caliente en vez de recrearlo. Cambiar la URI aquí sí reiniciaría el stream.
     *
     * El título de la emisora pasa a `artist`: en la notificación queda "Bby wow / Rock FM", que es lo que
     * se espera de una radio y deja claro de dónde sale la canción.
     */
    private suspend fun applyRadioMetadata(title: String?, artwork: String?) =
        withContext(Dispatchers.Main) {
            val item = player.currentMediaItem ?: return@withContext
            if (!item.mediaId.isRadio()) return@withContext

            val station = RadioLibrary.byPlayableId(item.mediaId)
            val stationName = station?.name ?: item.mediaMetadata.artist?.toString().orEmpty()
            val cover = artwork ?: station?.imageUrl

            player.replaceMediaItem(
                player.currentMediaItemIndex,
                item.buildUpon()
                    .setMediaMetadata(
                        item.mediaMetadata.buildUpon()
                            // Sin metadatos se vuelve al nombre de la emisora, que es lo que había antes:
                            // más vale eso que dejar colgado el título de la canción anterior.
                            .setTitle(title ?: stationName)
                            .setArtist(stationName)
                            .setArtworkUri(cover?.let(Uri::parse))
                            .build()
                    )
                    .build()
            )
        }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // Aviso al directorio de que se ha puesto una de sus emisoras: lo pide su política a cambio de
        // dejar usar la API sin clave, y es lo que alimenta el ranking con el que se ordenan las búsquedas.
        // Solo para las que vinieron de ahí, y sin molestar si falla.
        mediaItem?.mediaId?.takeIf { it.isRadio() }?.let { id ->
            RadioLibrary.byPlayableId(id)?.directoryId?.let { directoryId ->
                coroutineScope.launch { runCatching { RadioBrowser.reportPlay(directoryId) } }
            }
        }

        if (
            AppearancePreferences.hideExplicit &&
            mediaItem?.mediaMetadata?.extras?.songBundle?.explicit == true
        ) {
            // De una sola vez al siguiente permitido: saltar de uno en uno desde aquí encadena transiciones
            // sin soltar el hilo principal, y con toda la cola explícita no acaba nunca.
            val next = nextAllowedIndex(player.mediaItemCount, player.currentMediaItemIndex) { index ->
                player.getMediaItemAt(index).mediaMetadata.extras?.songBundle?.explicit != true
            }
            if (next != null) {
                player.seekTo(next, C.TIME_UNSET)
                return
            }
            // Nada que se pueda poner. Aplazado, porque quien acaba de cambiar la cola le da a "play" después.
            handler.post { if (player.currentMediaItem?.mediaId == mediaItem.mediaId) player.pause() }
        }

        mediaItemState.update { mediaItem }

        // Solo para radios: para una canción, el título ya lo trae el propio `MediaItem`.
        radioNowPlaying.track(
            mediaItem?.mediaId?.takeIf { it.isRadio() }?.removePrefix(RADIO_KEY_PREFIX)
        )

        maybeRecoverPlaybackError()
        maybeNormalizeVolume()
        maybeFade()
        maybeProcessRadio()

        with(bitmapProvider) {
            when {
                mediaItem == null -> load(null)
                mediaItem.mediaMetadata.artworkUri == lastUri -> load(mediaItem.coverRequest)
            }
        }

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
            updateMediaSessionQueue(player.currentTimeline)
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        updateMediaSessionQueue(timeline)
        maybeSavePlayerQueue()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = maybeFade()

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_READY) return
        recoveryAttempts = 0
        isRecovering = false
    }

    /**
     * Emisoras a las que ya se les pidió una URL fresca al directorio en esta sesión. Una por emisora: si
     * el directorio da la misma que ya falla, insistir solo alarga el fallo.
     */
    private val refreshedStations = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Una emisora del directorio que falla puede haberse **mudado de servidor**, no estar caída.
     *
     * Pasó de verdad: una Cadena SER guardada apuntaba a `21493.live.streamtheworld.com`, un nodo que ya ni
     * resuelve en DNS, mientras el directorio daba otra dirección que funcionaba. Sin esto la emisora se
     * queda muerta en la lista para siempre y no hay forma de saber por qué.
     *
     * Devuelve `true` si se va a preguntar; si el directorio no da nada mejor, el fallo acaba igualmente en
     * [handlePlaybackError]. Solo para las que vinieron del directorio: de una URL pegada a mano no hay a
     * quién preguntar.
     */
    private fun tryRefreshFromDirectory(mediaItem: MediaItem?, error: PlaybackException): Boolean {
        val id = mediaItem?.mediaId?.takeIf { it.isRadio() } ?: return false
        val station = RadioLibrary.byPlayableId(id) ?: return false
        val uuid = station.directoryId?.takeIf { it.isNotBlank() } ?: return false
        if (!refreshedStations.add(station.id)) return false

        isRecovering = true
        coroutineScope.launch {
            val fresh = runCatching { RadioBrowser.byUuid(uuid)?.url }.getOrNull()
            // Sin respuesta (lo normal sin cobertura) no cuenta como preguntada.
            if (fresh == null) refreshedStations.remove(station.id)

            val moved = fresh?.takeIf { it != station.streamUrl }
            if (moved != null) RadioLibrary.updateStreamUrl(station.id, from = station.streamUrl, to = moved)

            withContext(Dispatchers.Main) {
                if (moved != null) replaceStation(id, station.copy(streamUrl = moved))
                else if (player.playerError != null && player.currentMediaItem?.mediaId == id) {
                    handlePlaybackError(error)
                    updatePlaybackState()
                }
            }
        }
        return true
    }

    /** Cambia la emisora en la cola: el id lleva dentro la URL, y "anterior" volvería a la dirección muerta. */
    private fun replaceStation(id: String, station: RadioStation) {
        val index = (0 until player.mediaItemCount)
            .firstOrNull { player.getMediaItemAt(it).mediaId == id }
            ?: return
        player.replaceMediaItem(index, station.asMediaItem())
        // Sin `play()`: si estaba en pausa (o recién restaurada al abrir la app), en pausa se queda.
        if (player.currentMediaItemIndex == index) player.prepare()
    }

    /** Reintenta lo que falló, si es que se seguía queriendo oír. */
    private fun recoverPlayback() {
        handler.removeCallbacks(recoveryRunnable)
        if (player.playerError != null && player.playWhenReady) player.prepareAgain()
    }

    private fun scheduleRecovery(error: PlaybackException): Boolean {
        val recoverable = error.isConnectionError() ||
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
        if (!player.playWhenReady || !recoverable) return false
        val delay = recoveryDelayMillis(recoveryAttempts) ?: return false

        recoveryAttempts++
        isRecovering = true
        handler.removeCallbacks(recoveryRunnable)
        handler.postDelayed(recoveryRunnable, delay)
        return true
    }

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)

        // Antes que nada: si es una emisora del directorio, puede que solo se haya mudado de servidor.
        if (!tryRefreshFromDirectory(player.currentMediaItem, error)) handlePlaybackError(error)
    }

    private fun handlePlaybackError(error: PlaybackException) {
        isRecovering = false
        // Un túnel no es motivo para saltarse la canción: primero se espera a que vuelva la conexión.
        if (scheduleRecovery(error)) return

        if (!PlayerPreferences.skipOnError || !player.hasNextMediaItem()) return

        val prev = player.currentMediaItem ?: return
        player.seekToNextMediaItem()

        ServiceNotifications.autoSkip.sendNotification(this) {
            this
                .setSmallIcon(R.drawable.app_icon)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setOnlyAlertOnce(false)
                .setContentIntent(activityPendingIntent<MainActivity>())
                .setContentText(
                    prev.mediaMetadata.title?.let {
                        getString(R.string.skip_on_error_notification, it)
                    } ?: getString(R.string.skip_on_error_notification_unknown_song)
                )
                .setContentTitle(getString(R.string.skip_on_error))
        }
    }

    private fun updateMediaSessionQueue(timeline: Timeline) {
        val builder = MediaDescription.Builder()

        val currentMediaItemIndex = player.currentMediaItemIndex
        val lastIndex = timeline.windowCount - 1
        var startIndex = currentMediaItemIndex - 7
        var endIndex = currentMediaItemIndex + 7

        if (startIndex < 0) endIndex -= startIndex

        if (endIndex > lastIndex) {
            startIndex -= (endIndex - lastIndex)
            endIndex = lastIndex
        }

        startIndex = startIndex.coerceAtLeast(0)

        val window = Timeline.Window()
        val mediaItems = List(endIndex - startIndex + 1) { index ->
            timeline.getWindow(index + startIndex, window).mediaItem
        }

        mediaSession.setQueue(
            mediaItems.mapIndexed { index, mediaItem ->
                MediaSession.QueueItem(
                    builder
                        .setMediaId(mediaItem.mediaId)
                        .setTitle(mediaItem.mediaMetadata.title)
                        .setSubtitle(mediaItem.mediaMetadata.artist)
                        .setIconUri(CoverArt.known(mediaItem.coverRequest, AUTO_COVER_SIZE)?.toUri())
                        .build(),
                    (index + startIndex).toLong()
                )
            }
        )

        resolveQueueCovers(mediaItems)
    }

    private var queueCoversJob: Job? = null

    /**
     * Busca las portadas que falten de la cola y, si llega alguna, la vuelve a publicar. Lo que no se pudo
     * preguntar (sin cobertura) sigue pendiente para la próxima vez que cambie la cola.
     */
    private fun resolveQueueCovers(mediaItems: List<MediaItem>) {
        val pending = mediaItems.map { it.coverRequest }.filter(CoverArt::needsLookup)
        if (pending.isEmpty()) return

        queueCoversJob?.cancel()
        queueCoversJob = coroutineScope.launch {
            // `count` y no `any`: hay que pasar por todas.
            val found = pending.count { request ->
                CoverArt.forSong(request, AUTO_COVER_SIZE)
                !CoverArt.needsLookup(request)
            }
            // `player` y `mediaSession` solo se tocan desde el hilo de la aplicación.
            if (found > 0) withContext(Dispatchers.Main) {
                runCatching { updateMediaSessionQueue(player.currentTimeline) }
            }
        }
    }

    private fun maybeRecoverPlaybackError() {
        if (player.playerError != null) player.prepare()
    }

    private fun maybeProcessRadio() {
        if (player.mediaItemCount - player.currentMediaItemIndex > 3) return
        // Una emisora no es parte de la radio de YouTube que sonara antes: no se le cuelgan canciones detrás.
        if (player.currentMediaItem?.mediaId?.isRadio() == true) return
        if (radioFillJob?.isActive == true) return

        val radio = radio ?: return
        radioFillJob = coroutineScope.launch(Dispatchers.Main) {
            val items = radio.process()
            if (this@PlayerService.radio === radio) player.addMediaItems(items)
        }
    }

    private fun maybeSavePlayerQueue() {
        // Mientras se restaura, el reproductor está vacío: guardar ahora borraría la cola que se va a leer.
        if (!PlayerPreferences.persistentQueue || isRestoringQueue) return

        val mediaItems = player.currentTimeline.mediaItems
        val mediaItemIndex = player.currentMediaItemIndex
        val mediaItemPosition = player.currentPosition

        transaction {
            runCatching {
                Database.clearQueue()
                Database.insert(
                    mediaItems.mapIndexed { index, mediaItem ->
                        QueuedMediaItem(
                            mediaItem = mediaItem,
                            position = if (index == mediaItemIndex) mediaItemPosition else null
                        )
                    }
                )
            }
        }
    }

    private fun maybeRestorePlayerQueue() {
        if (!PlayerPreferences.persistentQueue) return

        isRestoringQueue = true
        transaction {
            val queue = runCatching { Database.queue() }.getOrDefault(emptyList())
            handler.post { restorePlayerQueue(queue) }
        }
    }

    private fun restorePlayerQueue(queue: List<QueuedMediaItem>) {
        isRestoringQueue = false

        // Si mientras tanto ya se ha puesto algo (el coche, un enlace), eso manda.
        if (queue.isNotEmpty() && player.mediaItemCount == 0) runCatching {
            val index = queue
                .indexOfFirst { it.position != null }
                .coerceAtLeast(0)

            player.setMediaItems(
                /* mediaItems = */
                queue.map { item ->
                    item.mediaItem.buildUpon()
                        .setUri(playableUri(item.mediaItem.mediaId))
                        .setCustomCacheKey(item.mediaItem.mediaId)
                        .build()
                        .apply {
                            mediaMetadata.extras?.songBundle?.apply {
                                isFromPersistentQueue = true
                            }
                        }
                },
                /* startIndex = */
                index,
                /* startPositionMs = */
                queue[index].position ?: C.TIME_UNSET
            )
            player.prepare()

            isNotificationStarted = tryStartForeground()
        }

        if (playAfterRestore) {
            playAfterRestore = false
            playOrDefault()
        }
    }

    /**
     * Pasa a primer plano, si el sistema deja: desde Android 12 no se puede arrancar en segundo plano sin un
     * motivo, y eso llega como una excepción.
     */
    private fun tryStartForeground() = runCatching {
        startForegroundService(this@PlayerService, intent<PlayerService>())
        startForeground()
    }.onFailure { Log.w(TAG, "Couldn't start in the foreground", it) }.isSuccess

    /** "Play" a secas. Sirve también con el reproductor vacío o parado, que es como lo encuentra el coche. */
    private fun playOrDefault() {
        when {
            isRestoringQueue -> playAfterRestore = true
            player.mediaItemCount > 0 -> player.resume()
            else -> playRequest { mediaIdResolver.default() }
        }
    }

    private fun playRequest(load: suspend () -> PlayRequest?) {
        playRequestJob?.cancel()
        playRequestJob = coroutineScope.launch {
            val request = runCatching { load() }
                .onFailure { it.printStackTrace() }
                .getOrNull()
                ?.takeIf { it.items.isNotEmpty() }

            withContext(Dispatchers.Main) {
                if (request != null) {
                    binder.stopRadio()
                    player.forcePlayAtIndex(request.items, request.index)
                } else if (player.currentMediaItem == null) {
                    // Pudo arrancar en primer plano por una tecla de "play", y no hay nada que poner.
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        // Android Auto (y cualquier cambio de ruta de audio) **recrea la sesión de audio**. Los efectos
        // (graves, normalización, reverb) se crearon atados al sessionId ANTERIOR, así que tras reconectar
        // dejan de aplicarse — y operar sobre un efecto de una sesión muerta es la causa más plausible del
        // corte en el coche. Se liberan y se reconstruyen con el sessionId nuevo. Todo en runCatching: si
        // algún efecto no se puede recrear, no debe tumbar la reproducción.
        //
        // El job de normalización se cancela ANTES de liberar nada. Colecta dos flows de la BD y sigue vivo
        // entre canciones, así que al liberar el efecto por debajo se quedaba con una referencia a un
        // `LoudnessEnhancer` ya liberado: el `?.` no salva de eso —el objeto no es null, está muerto— y
        // `setTargetGain` sobre un efecto liberado lanza. Al ir dentro de un `runCatching` que envuelve TODO
        // el `collectLatest`, no reventaba, pero mataba el job: la normalización dejaba de aplicarse en
        // silencio justo al conectar el coche. `maybeNormalizeVolume()` lo relanza más abajo.
        volumeNormalizationJob?.cancel()
        volumeNormalizationJob = null
        runCatching { loudnessEnhancer?.release() }; loudnessEnhancer = null
        runCatching { bassBoost?.release() }; bassBoost = null
        runCatching { reverb?.release() }; reverb = null
        maybeBassBoost()   // recrea graves; si están OFF, ya encadena maybeNormalizeVolume() dentro
        maybeReverb()
        if (PlayerPreferences.bassBoost) maybeNormalizeVolume()  // si están ON, maybeBassBoost no la llamó
    }

    /** Sigue el fundido mientras suene una canción. Las radios no tienen principio ni final. */
    private fun maybeFade() {
        fadeJob?.cancel()
        val window = (PlayerPreferences.fadeSeconds * 1000).toLong()
        if (window <= 0 || player.currentMediaItem?.mediaId?.isRadio() == true) {
            player.volume = 1f
            return
        }

        fun update() = fadeFactor(player.currentPosition, player.duration, window).also { player.volume = it }

        // Ya, y no en la primera vuelta: si no, la canción empezaría a todo volumen.
        update()
        if (player.isPlaying) fadeJob = coroutineScope.launch(Dispatchers.Main) {
            while (isActive) delay(if (update() < 1f) FADE_TICK else IDLE_FADE_TICK)
        }
    }

    private fun maybeNormalizeVolume() {
        if (!PlayerPreferences.volumeNormalization) {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
            loudnessEnhancer = null
            volumeNormalizationJob?.cancel()
            volumeNormalizationJob?.invokeOnCompletion { volumeNormalizationJob = null }
            player.volume = 1f
            return
        }

        runCatching {
            if (loudnessEnhancer == null) loudnessEnhancer = LoudnessEnhancer(player.audioSessionId)
        }.onFailure { return }

        val songId = player.currentMediaItem?.mediaId ?: return
        volumeNormalizationJob?.cancel()
        volumeNormalizationJob = coroutineScope.launch {
            runCatching {
                fun Float?.toMb() = ((this ?: 0f) * 100).toInt()

                Database.loudnessDb(songId).cancellable().collectLatest { loudness ->
                    val loudnessMb = loudness.toMb().let {
                        if (it !in -2000..2000) {
                            withContext(Dispatchers.Main) {
                                toast(
                                    getString(
                                        R.string.loudness_normalization_extreme,
                                        getString(R.string.format_db, (it / 100f).toString())
                                    )
                                )
                            }

                            0
                        } else {
                            it
                        }
                    }

                    Database.loudnessBoost(songId).cancellable().collectLatest { boost ->
                        withContext(Dispatchers.Main) {
                            // `runCatching` AQUÍ dentro, y no solo alrededor de todo el bloque: si el efecto
                            // muere bajo los pies (cambio de ruta de audio, el coche, unos cascos), esto
                            // lanza y la excepción se llevaba por delante el job entero, que es quien
                            // mantiene la normalización viva. Así se pierde una actualización de ganancia,
                            // no la normalización de la sesión.
                            runCatching {
                                loudnessEnhancer?.setTargetGain(
                                    PlayerPreferences.volumeNormalizationBaseGain.toMb() + boost.toMb() - loudnessMb
                                )
                                loudnessEnhancer?.enabled = true
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("CyclomaticComplexMethod") // TODO: evaluate CyclomaticComplexMethod threshold
    private fun maybeSponsorBlock() {
        poiTimestamp = null

        if (!PlayerPreferences.sponsorBlockEnabled) {
            sponsorBlockJob?.cancel()
            sponsorBlockJob?.invokeOnCompletion { sponsorBlockJob = null }
            return
        }

        sponsorBlockJob?.cancel()
        sponsorBlockJob = coroutineScope.launch {
            mediaItemState.onStart { emit(mediaItemState.value) }.collectLatest { mediaItem ->
                poiTimestamp = null
                // En un directo no hay tramos que saltar, y pedirlos sería mandar a sponsor.ajay.app el
                // hash de algo que no es un vídeo.
                val mediaId = mediaItem?.mediaId?.takeUnless { it.isRadio() } ?: return@collectLatest
                val videoId = mediaId
                    .removePrefix("https://youtube.com/watch?v=")
                    .takeIf { it.isNotBlank() } ?: return@collectLatest

                val segments = SponsorBlock
                    // Endpoint por hash de prefijo: no manda el videoID en claro a sponsor.ajay.app.
                    .segmentsByHash(videoId)
                    ?.onFailure { it.printStackTrace() }
                    ?.getOrNull()
                    ?: return@collectLatest

                poiTimestamp =
                    segments.find { it.category == Category.PoiHighlight }?.start?.inWholeMilliseconds

                val skips = segments
                    .filter { it.action == Action.Skip }
                    .map { it.start.inWholeMilliseconds..it.end.inWholeMilliseconds }
                    .sortedBy { it.first }
                if (skips.isEmpty()) return@collectLatest

                skipSegments(mediaId, skips)
            }
        }
    }

    private suspend fun skipSegments(mediaId: String, segments: List<LongRange>) {
        while (true) {
            // En pausa no hay nada que saltar, ni por qué molestar al hilo principal.
            if (!playingNow) {
                delay(SPONSORBLOCK_IDLE_DELAY)
                continue
            }

            val step = withContext(Dispatchers.Main) {
                if (player.currentMediaItem?.mediaId != mediaId) return@withContext null

                sponsorBlockStep(
                    segments = segments,
                    position = player.currentPosition,
                    speed = player.playbackParameters.speed
                ).also { if (it is SponsorBlockStep.SkipTo) player.seekTo(it.position) }
            }

            delay((step as? SponsorBlockStep.Wait)?.millis ?: SPONSORBLOCK_IDLE_DELAY)
        }
    }

    private fun maybeBassBoost() {
        if (!PlayerPreferences.bassBoost) {
            runCatching {
                bassBoost?.enabled = false
                bassBoost?.release()
            }
            bassBoost = null
            maybeNormalizeVolume()
            return
        }

        runCatching {
            if (bassBoost == null) bassBoost = BassBoost(0, player.audioSessionId)
            bassBoost?.setStrength(PlayerPreferences.bassBoostLevel.toShort())
            bassBoost?.enabled = true
        }.onFailure {
            toast(getString(R.string.error_bassboost_init))
        }
    }

    private fun maybeReverb() {
        if (PlayerPreferences.reverb == PlayerPreferences.Reverb.None) {
            runCatching {
                reverb?.enabled = false
                player.clearAuxEffectInfo()
                reverb?.release()
            }
            reverb = null
            return
        }

        runCatching {
            if (reverb == null) reverb = PresetReverb(1, player.audioSessionId)
            reverb?.preset = PlayerPreferences.reverb.preset
            reverb?.enabled = true
            reverb?.id?.let { player.setAuxEffectInfo(AuxEffectInfo(it, 1f)) }
        }
    }

    private fun maybeShowSongCoverInLockScreen() = handler.post {
        val bitmap = if (isAtLeastAndroid13 || AppearancePreferences.isShowingThumbnailInLockscreen) {
            bitmapProvider.bitmap
        } else {
            null
        }
        // La misma que el bitmap: el coche prefiere la dirección, y con la original salía otra, y pequeña.
        val uri = bitmapProvider.coverUrl

        metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, bitmap)
        metadataBuilder.putString(MediaMetadata.METADATA_KEY_ART_URI, uri)

        metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap)
        metadataBuilder.putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, uri)

        if (isAtLeastAndroid13 && player.currentMediaItemIndex == 0) {
            metadataBuilder.putText(
                MediaMetadata.METADATA_KEY_TITLE,
                "${player.mediaMetadata.title} "
            )
        }

        mediaSession.setMetadata(metadataBuilder.build())
    }

    private fun maybeResumePlaybackWhenDeviceConnected() {
        if (!isAtLeastAndroid6) return

        if (!PlayerPreferences.resumePlaybackWhenDeviceConnected) {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
            audioDeviceCallback = null
            return
        }
        if (audioManager == null) audioManager = getSystemService<AudioManager>()

        // Idempotente: se desregistra el callback anterior antes de crear otro. La función se llama ≥2 veces al
        // arrancar (onCreate + emisión inicial de la preferencia), y sin esto el primer callback quedaba
        // registrado en AudioManager sin referencia (fuga del servicio + play() redundantes).
        audioDeviceCallback?.let { audioManager?.unregisterAudioDeviceCallback(it) }

        // Al registrarse, Android avisa como "nuevos" de los dispositivos que YA estaban conectados: sin
        // descontarlos, abrir la app con los cascos puestos se ponía a sonar sola.
        val known = audioManager
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .orEmpty()
            .mapTo(mutableSetOf()) { it.id }

        audioDeviceCallback = object : AudioDeviceCallback() {
            private fun canPlayMusic(audioDeviceInfo: AudioDeviceInfo) =
                audioDeviceInfo.isSink && (
                    audioDeviceInfo.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    )
                    .let {
                        if (!isAtLeastAndroid8) {
                            it
                        } else {
                            it || audioDeviceInfo.type == AudioDeviceInfo.TYPE_USB_HEADSET
                        }
                    }

            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                val new = addedDevices.filter { known.add(it.id) }
                if (!player.isPlaying && player.mediaItemCount > 0 && new.any(::canPlayMusic)) player.resume()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
                removedDevices.forEach { known.remove(it.id) }
            }
        }

        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, handler)
    }

    private fun openEqualizer() =
        EqualizerIntentBundleAccessor.sendOpenEqualizer(player.audioSessionId)

    private fun closeEqualizer() =
        EqualizerIntentBundleAccessor.sendCloseEqualizer(player.audioSessionId)

    private fun updatePlaybackState() = coroutineScope.launch {
        playbackStateMutex.withLock {
            withContext(Dispatchers.Main) {
                val state = player.androidPlaybackState
                mediaSession.setPlaybackState(
                    stateBuilder
                        .setState(
                            state,
                            player.currentPosition,
                            player.playbackParameters.speed,
                            SystemClock.elapsedRealtime()
                        )
                        .setBufferedPosition(player.bufferedPosition)
                        .setErrorMessage(if (state == PlaybackState.STATE_ERROR) playbackErrorMessage() else null)
                        .build()
                )
            }
        }
    }

    private val Player.androidPlaybackState
        get() = when (playbackState) {
            Player.STATE_BUFFERING -> if (playWhenReady) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PAUSED

            Player.STATE_READY -> if (playWhenReady) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED

            Player.STATE_ENDED -> PlaybackState.STATE_STOPPED

            Player.STATE_IDLE -> when {
                playerError == null -> PlaybackState.STATE_NONE
                !playWhenReady -> PlaybackState.STATE_PAUSED
                isRecovering -> PlaybackState.STATE_BUFFERING
                else -> PlaybackState.STATE_ERROR
            }

            else -> PlaybackState.STATE_NONE
        }

    private fun playbackErrorMessage() = getString(
        if (player.playerError?.isConnectionError() == true) R.string.error_network
        else R.string.error_unknown_playback
    )

    // legacy behavior may cause inconsistencies, but not available on sdk 24 or lower
    @Suppress("DEPRECATION")
    override fun onEvents(player: Player, events: Player.Events) {
        // Sin duración se publican igual, con -1: un directo no la tiene nunca, y una canción la tiene solo cuando
        // ya ha cargado. Esperándola, la notificación y Android Auto seguían enseñando el título de la anterior.
        val unknownDuration = player.duration == C.TIME_UNSET
        if (player.currentMediaItem != null) {
            mediaSession.setMetadata(
                metadataBuilder
                    .putText(
                        MediaMetadata.METADATA_KEY_TITLE,
                        player.mediaMetadata.title?.toString().orEmpty()
                    )
                    .putText(
                        MediaMetadata.METADATA_KEY_ARTIST,
                        player.mediaMetadata.artist?.toString().orEmpty()
                    )
                    .putText(
                        MediaMetadata.METADATA_KEY_ALBUM,
                        player.mediaMetadata.albumTitle?.toString().orEmpty()
                    )
                    .putLong(
                        MediaMetadata.METADATA_KEY_DURATION,
                        if (unknownDuration) -1L else player.duration
                    )
                    .build()
            )
        }

        playingNow = player.isPlaying

        updatePlaybackState()

        if (
            !events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_IS_LOADING_CHANGED,
                Player.EVENT_MEDIA_METADATA_CHANGED
            )
        ) {
            return
        }

        val notification = notification()
        updateWidget()

        if (notification == null) {
            isNotificationStarted = false
            makeInvincible(false)
            stopForeground(false)
            closeEqualizer()
            ServiceNotifications.default.cancel(this)
            return
        }

        if (player.shouldBePlaying && !isNotificationStarted) {
            isNotificationStarted = tryStartForeground()
            if (!isNotificationStarted) {
                // Sonar sin estar en primer plano dura lo que el sistema tarde en matar el proceso.
                player.pause()
                return
            }
            makeInvincible(false)
            openEqualizer()
        } else {
            if (!player.shouldBePlaying) {
                isNotificationStarted = false
                stopForeground(false)
                makeInvincible(true)
                closeEqualizer()
            }
            updateNotification()
        }
    }

    private fun notification(): (NotificationCompat.Builder.() -> NotificationCompat.Builder)? {
        if (player.currentMediaItem == null) return null

        val mediaMetadata = player.mediaMetadata

        bitmapProvider.load(
            request = player.currentMediaItem?.coverRequest?.copy(
                artworkUri = mediaMetadata.artworkUri?.toString()
            )
        ) {
            maybeShowSongCoverInLockScreen()
            updateNotification()
        }

        return {
            this
                .setContentTitle(mediaMetadata.title?.toString().orEmpty())
                .setContentText(mediaMetadata.artist?.toString().orEmpty())
                .setSubText(player.playerError?.message)
                .setLargeIcon(bitmapProvider.bitmap)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setSmallIcon(
                    player.playerError?.let { R.drawable.alert_circle } ?: R.drawable.app_icon
                )
                .setOngoing(false)
                .setContentIntent(
                    activityPendingIntent<MainActivity>(flags = PendingIntent.FLAG_UPDATE_CURRENT)
                )
                .setDeleteIntent(broadcastPendingIntent<NotificationDismissReceiver>())
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .addAction(
                    R.drawable.play_skip_back,
                    getString(R.string.skip_back),
                    notificationActionReceiver.previous.pendingIntent
                )
                .let {
                    if (player.shouldBePlaying) {
                        it.addAction(
                            R.drawable.pause,
                            getString(R.string.pause),
                            notificationActionReceiver.pause.pendingIntent
                        )
                    } else {
                        it.addAction(
                            R.drawable.play,
                            getString(R.string.play),
                            notificationActionReceiver.play.pendingIntent
                        )
                    }
                }
                .addAction(
                    R.drawable.play_skip_forward,
                    getString(R.string.skip_forward),
                    notificationActionReceiver.next.pendingIntent
                )
                .addAction(
                    if (isLikedState.value) R.drawable.heart else R.drawable.heart_outline,
                    getString(R.string.like),
                    notificationActionReceiver.like.pendingIntent
                )
                .addAction(
                    if (PlayerPreferences.trackLoopEnabled) R.drawable.repeat_on else R.drawable.repeat,
                    getString(R.string.queue_loop),
                    notificationActionReceiver.loop.pendingIntent
                )
                .setStyle(
                    androidx.media.app.NotificationCompat.MediaStyle()
                        .setShowActionsInCompactView(0, 1, 2)
                        .setMediaSession(MediaSessionCompat.Token.fromToken(mediaSession.sessionToken))
                )
        }
    }

    private fun updateNotification() = runCatching {
        handler.post {
            notification()?.let { ServiceNotifications.default.sendNotification(this, it) }
            updateWidget()
        }
    }

    private fun updateWidget() {
        val metadata = player.currentMediaItem?.let { player.mediaMetadata }
        PlayerWidget.show(
            context = this,
            state = PlayerWidget.State(
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                isPlaying = player.shouldBePlaying,
                cover = bitmapProvider.bitmap.takeIf { metadata != null }
            )
        )
    }

    override fun startForeground() {
        notification()
            ?.let { ServiceNotifications.default.startForeground(this, it) }
    }

    private fun createMediaSourceFactory() = DefaultMediaSourceFactory(
        /* dataSourceFactory = */
        createYouTubeDataSourceResolverFactory(
            findMediaItem = { videoId ->
                withContext(Dispatchers.Main) {
                    player.findNextMediaItemById(videoId)
                }
            },
            context = applicationContext,
            cache = cache
        ),
        /* extractorsFactory = */
        DefaultExtractorsFactory()
    ).setLoadErrorHandlingPolicy(
        object : DefaultLoadErrorHandlingPolicy() {
            override fun isEligibleForFallback(exception: IOException) = true
        }
    )

    private fun createRendersFactory() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            val minimumSilenceDuration =
                PlayerPreferences.minimumSilence.coerceIn(1000L..2_000_000L)

            @Suppress("DEPRECATION")
            return DefaultAudioSink.Builder(applicationContext)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                .setAudioOffloadSupportProvider(
                    DefaultAudioOffloadSupportProvider(applicationContext)
                )
                .setAudioProcessorChain(
                    DefaultAudioProcessorChain(
                        arrayOf(),
                        SilenceSkippingAudioProcessor(
                            /* minimumSilenceDurationUs = */
                            minimumSilenceDuration,
                            /* silenceRetentionRatio = */
                            0.01f,
                            /* maxSilenceToKeepDurationUs = */
                            minimumSilenceDuration,
                            /* minVolumeToKeepPercentageWhenMuting = */
                            0,
                            /* silenceThresholdLevel = */
                            256
                        ),
                        SonicAudioProcessor()
                    )
                )
                .build()
                .apply {
                    if (isAtLeastAndroid10) setOffloadMode(AudioSink.OFFLOAD_MODE_DISABLED)
                }
        }
    }

    @Stable
    inner class Binder : AndroidBinder() {
        val player: ExoPlayer
            get() = this@PlayerService.player

        val cache: Cache
            get() = this@PlayerService.cache

        val mediaSession
            get() = this@PlayerService.mediaSession

        val sleepTimerMillisLeft: StateFlow<Long?>?
            get() = timerJob?.millisLeft

        private var radioJob: Job? = null

        var isLoadingRadio by mutableStateOf(false)
            private set

        var invincible
            get() = isInvincibilityEnabled
            set(value) {
                isInvincibilityEnabled = value
            }

        val poiTimestamp get() = this@PlayerService.poiTimestamp

        fun setBitmapListener(listener: ((Bitmap?) -> Unit)?) = bitmapProvider.setListener(listener)

        @kotlin.OptIn(FlowPreview::class)
        fun startSleepTimer(delayMillis: Long) {
            timerJob?.cancel()

            timerJob = coroutineScope.timer(delayMillis) {
                ServiceNotifications.sleepTimer.sendNotification(this@PlayerService) {
                    this
                        .setContentTitle(getString(R.string.sleep_timer_ended))
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .setAutoCancel(true)
                        .setOnlyAlertOnce(true)
                        .setShowWhen(true)
                        .setSmallIcon(R.drawable.app_icon)
                }

                handler.post {
                    player.pause()
                    player.stop()

                    glyphInterface.glyph {
                        turnOff()
                    }
                }
            }.also { job ->
                glyphInterface.progress(
                    job
                        .millisLeft
                        .takeWhile { it != null }
                        .debounce(500.milliseconds)
                        .map { ((it ?: 0L) / delayMillis.toFloat() * 100).toInt() }
                )
            }
        }

        fun cancelSleepTimer() {
            timerJob?.cancel()
            timerJob = null
        }

        fun setupRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = true)

        fun playRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = false)

        private fun startRadio(endpoint: NavigationEndpoint.Endpoint.Watch?, justAdd: Boolean) {
            radioJob?.cancel()
            radioFillJob?.cancel()
            radio = null

            YouTubeRadio(
                endpoint?.videoId,
                endpoint?.playlistId,
                endpoint?.playlistSetVideoId,
                endpoint?.params
            ).let { radioData ->
                isLoadingRadio = true
                radioJob = coroutineScope.launch {
                    val items = radioData.process().let { Database.filterBlacklistedSongs(it) }

                    withContext(Dispatchers.Main) {
                        if (justAdd) {
                            player.addMediaItems(items.drop(1))
                        } else {
                            player.forcePlayFromBeginning(items)
                        }
                    }

                    radio = radioData
                    isLoadingRadio = false
                }
            }
        }

        fun stopRadio() {
            isLoadingRadio = false
            radioJob?.cancel()
            radioFillJob?.cancel()
            radio = null
        }

        /**
         * This method should ONLY be called when the application (sc. activity) is in the foreground!
         */
        fun restartForegroundOrStop() {
            player.pause()
            isInvincibilityEnabled = false
            stopSelf()
        }

        /** Quita el audio guardado de una canción, la haya descargado el usuario o no. */
        fun forget(id: String) {
            Downloads.remove(applicationContext, id)
            cache.removeResource(id)
        }

        /** Vacía la caché de canciones, menos las descargas y la que suena. */
        fun clearSongCache() {
            val playing = player.currentMediaItem?.mediaId
            coroutineScope.launch {
                runCatching {
                    Downloads.load(createDatabaseProvider(applicationContext))
                    cache.keys
                        .filter { it != playing && it !in Downloads.kept.value }
                        .forEach(cache::removeResource)
                }.onFailure { it.printStackTrace() }
            }
        }

        fun isCached(song: SongWithContentLength) = isCached(applicationContext, song)

        /** Pone algo del navegador del coche: una lista, una canción, lo más escuchado… */
        fun playFromMediaId(id: String) {
            val found = MediaId(id).searchResult
            if (found != null) playRadio(NavigationEndpoint.Endpoint.Watch(videoId = found))
            else playRequest { mediaIdResolver.resolve(id) }
        }

        fun playFromSearch(query: String) {
            // "Pon música", sin decir cuál.
            if (query.isBlank()) {
                handler.post { playOrDefault() }
                return
            }

            coroutineScope.launch {
                searchSongs(query)
                    .firstOrNull()
                    ?.info
                    ?.endpoint
                    ?.let { playRadio(it) }
            }
        }
    }

    private fun likeAction() = mediaItemState.value?.let { mediaItem ->
        query {
            runCatching {
                Database.like(
                    songId = mediaItem.mediaId,
                    likedAt = if (isLikedState.value) null else System.currentTimeMillis()
                )
            }
        }
    }.let { }

    private fun loopAction() {
        PlayerPreferences.trackLoopEnabled = !PlayerPreferences.trackLoopEnabled
    }

    /**
     * El único callback de la sesión, también para Android Auto: cuando el coche ponía el suyo encima, los
     * botones que ese no implementaba (me gusta, bucle, velocidad) dejaban de responder en todas partes.
     */
    private inner class SessionCallback : MediaSession.Callback() {
        // Android solo toma esta tecla por "pausa" si ya está sonando: mientras carga la daba por "play", y ni el
        // widget ni los cascos podían pararla.
        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
            val key = IntentCompat.getParcelableExtra(mediaButtonIntent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            val loading = player.playWhenReady && player.androidPlaybackState == PlaybackState.STATE_BUFFERING
            if (key?.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || !loading)
                return super.onMediaButtonEvent(mediaButtonIntent)

            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) player.pause()
            return true
        }

        override fun onPlay() = playOrDefault()
        override fun onPause() = player.pause()
        override fun onSkipToPrevious() = runCatching(player::forceSeekToPrevious).let { }
        override fun onSkipToNext() = runCatching(player::forceSeekToNext).let { }
        override fun onSeekTo(pos: Long) = player.seekTo(pos)
        override fun onStop() = player.pause()
        override fun onRewind() = player.seekToDefaultPosition()
        override fun onSkipToQueueItem(id: Long) =
            runCatching { player.seekToDefaultPosition(id.toInt()) }.let { }

        override fun onSetPlaybackSpeed(speed: Float) {
            PlayerPreferences.speed = speed.coerceIn(0.01f..2f)
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            binder.playFromSearch(query.orEmpty())
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            if (mediaId == null) return
            binder.playFromMediaId(mediaId)
        }

        override fun onCustomAction(action: String, extras: Bundle?) {
            super.onCustomAction(action, extras)
            when (action) {
                LIKE_ACTION -> likeAction()
                LOOP_ACTION -> loopAction()
            }
        }
    }

    inner class NotificationActionReceiver internal constructor() :
        ActionReceiver("app.vigroove.android") {
        val pause by action { _, _ ->
            player.pause()
        }
        val play by action { _, _ ->
            playOrDefault()
        }
        val next by action { _, _ ->
            player.forceSeekToNext()
        }
        val previous by action { _, _ ->
            player.forceSeekToPrevious()
        }
        val like by action { _, _ ->
            likeAction()
        }
        val loop by action { _, _ ->
            loopAction()
        }
    }

    class NotificationDismissReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = with(context) {
            stopService(intent<PlayerService>())
            Unit
        }
    }

    companion object {
        private const val FADE_TICK = 100L
        private const val IDLE_FADE_TICK = 500L
        private const val DEFAULT_CACHE_DIRECTORY = "exoplayer"
        private const val DEFAULT_CHUNK_LENGTH = 512 * 1024L

        fun createDatabaseProvider(context: Context) = StandaloneDatabaseProvider(context)

        private var sharedCacheInstance: Cache? = null

        /**
         * La caché de audio del proceso: una sola, y no se cierra. `SimpleCache` no admite dos sobre la misma
         * carpeta, y el gestor de descargas (que media3 guarda para todo el proceso) se quedaba con la del
         * primer [PlayerService], ya cerrada en cuanto ese servicio moría.
         */
        @Synchronized
        fun sharedCache(context: Context): Cache =
            sharedCacheInstance ?: createCache(context.applicationContext).also { sharedCacheInstance = it }

        fun isCached(context: Context, song: SongWithContentLength) =
            song.contentLength?.let { sharedCache(context).isCached(song.song.id, 0L, it) } ?: false

        private fun createCache(
            context: Context,
            directoryName: String = DEFAULT_CACHE_DIRECTORY,
            size: ExoPlayerDiskCacheSize = DataPreferences.exoPlayerDiskCacheMaxSize
        ) = with(context) {
            val databaseProvider = createDatabaseProvider(context)
            val cacheEvictor = when (size) {
                ExoPlayerDiskCacheSize.Unlimited -> NoOpCacheEvictor()

                else -> KeepDownloadsEvictor(size.bytes) {
                    Downloads.load(databaseProvider)
                    Downloads.kept.value::contains
                }
            }

            // Fuera de `cacheDir`: ahí Android borra lo que quiera cuando falta espacio, descargas incluidas.
            val directory = relocate(
                from = cacheDir.resolve(directoryName),
                to = noBackupFilesDir.resolve(directoryName)
            )
            SimpleCache(directory, cacheEvictor, databaseProvider)
        }

        @Suppress("CyclomaticComplexMethod")
        fun createYouTubeDataSourceResolverFactory(
            context: Context,
            cache: Cache,
            chunkLength: Long? = DEFAULT_CHUNK_LENGTH,
            findMediaItem: suspend (videoId: String) -> MediaItem? = { null },
            uriCache: UriCache<String, Long?> = UriCache(),
            quickStarts: QuickStarts<FoundAudio> = QuickStarts(
                findStart = { YouTubeDLResponse.fromString(Dependencies.runStart(it)) },
                findWhole = ::findAudio
            )
        ): DataSource.Factory = ResolvingDataSource.Factory(
            ConditionalCacheDataSourceFactory(
                cacheDataSourceFactory = cache.readOnlyWhen { PlayerPreferences.pauseCache }.asDataSource,
                upstreamDataSourceFactory = ChunkedDataSourceFactory(context.defaultDataSource),
                // Sin `key` tampoco se cachea: son los segmentos de un HLS, y un directo no tiene fin
                // que guardar. `CacheDataSource` caería en usar la URI como clave y llenaría el disco con
                // trozos que nadie va a volver a oír.
                shouldCache = { !it.isLocal && !it.isLiveRadio && it.key != null }
            )
        ) { dataSpec ->
            // Sin `key` no hay nada que resolver, y NO es un error.
            //
            // El `key` es el id del vídeo de YouTube, y lo pone el `MediaItem`. Pero una fuente HLS pide su
            // playlist y cada uno de sus segmentos con DataSpecs propios, creados por la librería y **sin
            // key**: aquí reventaban contra el `error("A key must be set")`, y el fallo llegaba a la
            // pantalla como "error de reproducción desconocido". O sea que ninguna emisora `.m3u8` podía
            // funcionar, por muy bien que respondiera su servidor.
            //
            // Esas peticiones ya traen la URL definitiva, así que se dejan pasar tal cual.
            val mediaId = dataSpec.key?.removePrefix("https://youtube.com/watch?v=")
                ?: return@Factory dataSpec

            // RADIO: el `MediaItem` ya trae la URL real como URI, así que aquí no hay nada que resolver —
            // ni Innertube ni yt-dlp pintan nada y el dataSpec se devuelve intacto. Lo de no cachear se
            // decide aparte, en `shouldCache` (ver `isLiveRadio`): un directo no tiene fin que guardar.
            if (mediaId.isRadio()) return@Factory dataSpec

            fun DataSpec.ranged(contentLength: Long?) = contentLength?.let {
                if (chunkLength == null) return@let null

                val start = dataSpec.uriPositionOffset
                val length = (contentLength - start).coerceAtMost(chunkLength)
                val rangeText = "$start-${start + length}"

                this.subrange(start, length)
                    .withAdditionalHeaders(mapOf("Range" to "bytes=$rangeText"))
            } ?: this

            fun quickStart() =
                if (chunkLength == null || dataSpec.position != 0L) null
                else quickStarts.start(mediaId)?.let { start ->
                    dataSpec
                        .withUri(start.url.orEmpty().toUri())
                        .ranged(start.fileSize)
                }

            val cachedSpec = when {
                dataSpec.isLocal -> dataSpec
                chunkLength == null -> null
                cache.isCached(mediaId, dataSpec.position, chunkLength) -> dataSpec
                else -> cachedTail(cache, mediaId, dataSpec, chunkLength)
            }

            if (cachedSpec != null) {
                cachedSpec
            } else {
                uriCache[mediaId]?.let { cachedUri ->
                    dataSpec
                        .withUri(cachedUri.uri)
                        .ranged(cachedUri.meta)
                } ?: quickStart() ?: run {
                    val start = quickStarts.take(mediaId)
                    val (body, download) = runBlocking(Dispatchers.IO) {
                        start?.whole?.await() ?: findAudio(mediaId)
                    }
                    val youtubeFormat = body?.streamingData?.highestQualityFormat

                    val info = download.getOrNull()
                    // No ha contestado NADIE: eso es la red, no la canción.
                    if (info == null && body == null) throw UnreachableSourceException(download.exceptionOrNull())
                    if (info?.id != mediaId) throw VideoIdMismatchException()
                    val format = info.formats?.firstOrNull { it.formatId == info.formatId }

                    val uri =
                        runCatching { info.url?.toUri() }.getOrNull() ?: throw UnplayableException()

                    val mediaItem = runCatching {
                        runBlocking(Dispatchers.IO) { findMediaItem(mediaId) }
                    }.getOrNull()

                    val extras = mediaItem?.mediaMetadata?.extras?.songBundle
                    if (extras?.durationText == null) {
                        body
                            ?.streamingData
                            ?.highestQualityFormat
                            ?.approxDurationMs
                            ?.div(1000)
                            ?.let(DateUtils::formatElapsedTime)
                            ?.removePrefix("0")
                            ?.let { durationText ->
                                extras?.durationText = durationText
                                Database.updateDurationText(mediaId, durationText)
                            }
                    }

                    transaction {
                        runCatching {
                            mediaItem?.let(Database::insert)
                            Database.insert(
                                Format(
                                    songId = mediaId,
                                    itag = info.formatId?.toIntOrNull(),
                                    mimeType = youtubeFormat?.mimeType,
                                    bitrate = format?.abr?.let { it * 1000 }?.toLong(),
                                    loudnessDb = body?.playerConfig?.audioConfig?.normalizedLoudnessDb,
                                    contentLength = info.fileSize,
                                    lastModified = youtubeFormat?.lastModified
                                )
                            )
                        }
                    }

                    uriCache.push(
                        key = mediaId,
                        meta = info.fileSize,
                        uri = uri
                    )

                    // Lo guardado es de otro archivo: seguir con este sonaría roto. Al reintentar se empieza con él.
                    if (start != null && !start.file.isSameFile(info)) {
                        cache.removeResource(mediaId)
                        throw VideoIdMismatchException()
                    }

                    dataSpec
                        .withUri(uri)
                        .ranged(info.fileSize)
                }
            }
        }.handleUnknownErrors { error ->
            // Con un simple corte las URLs siguen valiendo; volver a sacarlas cuesta varios segundos.
            if (error !is IOException || error.findCause<InvalidResponseCodeException>() != null) uriCache.clear()
        }

        /** Pregunta a la vez a YouTube, por los datos de la canción, y a yt-dlp, por su audio. */
        private suspend fun findAudio(mediaId: String): FoundAudio = overlapping(
            headStart = RESOLVE_HEAD_START,
            first = { Innertube.player(PlayerBody(videoId = mediaId))?.getOrNull() },
            second = {
                runCatching { Dependencies.runDownload(mediaId) }
                    .mapCatching { YouTubeDLResponse.fromString(it) }
                    .onFailure { it.printStackTrace() }
            }
        )

        /** El final de una canción guardada, cuando lo que queda es menos que un trozo entero. */
        private fun cachedTail(cache: Cache, mediaId: String, dataSpec: DataSpec, chunkLength: Long): DataSpec? {
            val contentLength = cache.getContentMetadata(mediaId)
                .get(ContentMetadata.KEY_CONTENT_LENGTH, C.LENGTH_UNSET.toLong())
                .takeIf { it > 0 }
                ?: runCatching {
                    runBlocking(Dispatchers.IO) { Database.format(mediaId).first()?.contentLength }
                }.getOrNull()
            val length = tailLength(dataSpec.position, chunkLength, contentLength) ?: return null

            return when {
                !cache.isCached(mediaId, dataSpec.position, length) -> null

                // Con la longitud puesta: si no, al acabar lo guardado se iría a buscar más a la red.
                dataSpec.length == C.LENGTH_UNSET.toLong() -> dataSpec.subrange(0L, length)

                else -> dataSpec
            }
        }
    }
}
