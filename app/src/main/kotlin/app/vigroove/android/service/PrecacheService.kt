package app.vigroove.android.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.media3.exoplayer.workmanager.WorkManagerScheduler
import app.vigroove.android.Database
import app.vigroove.android.R
import app.vigroove.android.transaction
import app.vigroove.android.utils.ActionReceiver
import app.vigroove.android.utils.download
import app.vigroove.android.utils.toast
import app.vigroove.core.data.isRadio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds

private val executor = Executors.newCachedThreadPool()
private val coroutineScope = CoroutineScope(
    executor.asCoroutineDispatcher() +
        SupervisorJob() +
        CoroutineName("PrecacheService-Worker-Scope")
)

// While the class is not a singleton (lifecycle), there should only be one download state at a time
private val mutableDownloadState = MutableStateFlow(false)
val downloadState = mutableDownloadState.asStateFlow()

/** Ni lo que ya está en el móvil ni un directo, que no tiene fin. */
val MediaItem.isDownloadable get() = !isLocal && !mediaId.isRadio()

private const val DOWNLOAD_NOTIFICATION_UPDATE_INTERVAL = 1000L // default
private const val DOWNLOAD_WORK_NAME = "precacher-work"

@OptIn(UnstableApi::class)
class PrecacheService : DownloadService(
    /* foregroundNotificationId             = */ ServiceNotifications.download.notificationId!!,
    /* foregroundNotificationUpdateInterval = */ DOWNLOAD_NOTIFICATION_UPDATE_INTERVAL,
    /* channelId                            = */ ServiceNotifications.download.id,
    /* channelNameResourceId                = */ R.string.pre_cache,
    /* channelDescriptionResourceId         = */ 0
) {
    private val downloadNotificationHelper by lazy {
        DownloadNotificationHelper(
            /* context = */ this,
            /* channelId = */ ServiceNotifications.download.id
        )
    }

    private val notificationActionReceiver = NotificationActionReceiver()

    inner class NotificationActionReceiver : ActionReceiver("app.vigroove.android.precache") {
        // Quita lo que está en marcha o en cola, no lo ya descargado. Pausar no valía: media3 se queda en pausa
        // para todo el proceso, y las descargas siguientes no empezaban nunca.
        val cancel by action { _, _ ->
            manager?.let { manager ->
                manager.currentDownloads.forEach { manager.removeDownload(it.request.id) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        notificationActionReceiver.register()
        mutableDownloadState.update { false }
    }

    /**
     * Se llama UNA vez por proceso: media3 guarda el gestor y lo reutiliza en cada servicio que venga después.
     * Por eso nada de aquí dentro puede agarrarse a esta instancia.
     */
    @kotlin.OptIn(FlowPreview::class)
    override fun getDownloadManager(): DownloadManager {
        val context = applicationContext
        val cache = PlayerService.sharedCache(context)
        val changes = Channel<DownloadManager>(onBufferOverflow = BufferOverflow.DROP_OLDEST)

        coroutineScope.launch {
            changes
                .receiveAsFlow()
                .debounce(100.milliseconds)
                .collect { downloadManager ->
                    mutableDownloadState.update { !downloadManager.isIdle }
                }
        }

        return DownloadManager(
            /* context = */ context,
            /* databaseProvider = */ PlayerService.createDatabaseProvider(context),
            /* cache = */ cache,
            /* upstreamFactory = */ PlayerService.createYouTubeDataSourceResolverFactory(
                findMediaItem = { null },
                context = context,
                cache = cache,
                chunkLength = null
            ),
            /* executor = */ executor
        ).apply {
            maxParallelDownloads = 3
            minRetryCount = 1
            requirements = Requirements(Requirements.NETWORK)

            addListener(Downloads.listener)
            addListener(
                object : DownloadManager.Listener {
                    override fun onIdle(downloadManager: DownloadManager) =
                        mutableDownloadState.update { false }

                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?
                    ) = changes.trySend(downloadManager).let { }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download
                    ) = changes.trySend(downloadManager).let { }
                }
            )
        }.also { manager = it }
    }

    override fun getScheduler() = WorkManagerScheduler(this, DOWNLOAD_WORK_NAME)

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ) = NotificationCompat
        .Builder(
            /* context = */ this,
            /* notification = */ downloadNotificationHelper.buildProgressNotification(
                /* context            = */ this,
                /* smallIcon          = */ R.drawable.download,
                /* contentIntent      = */ null,
                /* message            = */ null,
                /* downloads          = */ downloads,
                /* notMetRequirements = */ notMetRequirements
            )
        )
        .setChannelId(ServiceNotifications.download.id)
        .addAction(
            NotificationCompat.Action.Builder(
                /* icon = */ R.drawable.close,
                /* title = */ getString(R.string.cancel),
                /* intent = */ notificationActionReceiver.cancel.pendingIntent
            ).build()
        )
        .build()

    override fun onDestroy() {
        super.onDestroy()

        unregisterReceiver(notificationActionReceiver)
        mutableDownloadState.update { false }
    }

    companion object {
        /** El gestor del proceso, para poder cancelar. Solo desde el hilo principal. */
        private var manager: DownloadManager? = null

        fun scheduleCache(context: Context, mediaItem: MediaItem) {
            if (!mediaItem.isDownloadable) return

            val downloadRequest = DownloadRequest
                .Builder(
                    /* id      = */ mediaItem.mediaId,
                    /* uri     = */ mediaItem.requestMetadata.mediaUri
                        ?: "https://youtube.com/watch?v=${mediaItem.mediaId}".toUri()
                )
                .setCustomCacheKey(mediaItem.mediaId)
                .setData(mediaItem.mediaId.encodeToByteArray())
                .build()

            transaction {
                runCatching {
                    Database.insert(mediaItem)
                }.also { if (it.isFailure) return@transaction }

                coroutineScope.launch {
                    context.download<PrecacheService>(downloadRequest).exceptionOrNull()?.let {
                        if (it is CancellationException) throw it

                        it.printStackTrace()
                        withContext(Dispatchers.Main) {
                            context.toast(context.getString(R.string.error_pre_cache))
                        }
                    }
                }
            }
        }
    }
}
