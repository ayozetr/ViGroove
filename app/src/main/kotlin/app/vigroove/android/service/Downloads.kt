@file:OptIn(UnstableApi::class)

package app.vigroove.android.service

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.TreeSet

private const val TAG = "Downloads"

/**
 * Las canciones que el usuario ha pedido guardar, que no son lo mismo que las que quedan en la caché por haberlas
 * oído: estas no se borran para hacer sitio.
 */
object Downloads {
    private val mutableKept = MutableStateFlow<Set<String>>(emptySet())
    val kept = mutableKept.asStateFlow()

    private var isLoaded = false

    /** Lee las de otras sesiones. Toca disco: nunca desde el hilo principal. */
    @Synchronized
    fun load(databaseProvider: DatabaseProvider) {
        if (isLoaded) return

        val saved = buildSet {
            DefaultDownloadIndex(databaseProvider).getDownloads().use { cursor ->
                while (cursor.moveToNext()) if (cursor.download.isKept) add(cursor.download.request.id)
            }
        }
        mutableKept.update { it + saved }
        isLoaded = true
    }

    /**
     * Olvida las que figuran como terminadas pero ya no tienen el audio entero: antes iban con el resto de la caché
     * y se borraban con ella. Así se pueden volver a descargar.
     */
    fun dropLost(databaseProvider: DatabaseProvider, cache: Cache) {
        val lost = buildSet {
            DefaultDownloadIndex(databaseProvider).getDownloads(Download.STATE_COMPLETED).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.download.request.id
                    val length = cursor.download.contentLength
                    val isWhole = if (length > 0L) cache.isCached(id, 0L, length) else id in cache.keys
                    if (!isWhole) add(id)
                }
            }
        }
        mutableKept.update { it - lost }
    }

    val listener = object : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) = mutableKept.update { if (download.isKept) it + download.request.id else it - download.request.id }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) =
            mutableKept.update { it - download.request.id }
    }

    /** Borra la descarga y su audio. */
    fun remove(context: Context, id: String) {
        if (id !in kept.value) return
        mutableKept.update { it - id }

        runCatching {
            DownloadService.sendRemoveDownload(
                /* context = */ context,
                /* clazz = */ PrecacheService::class.java,
                /* id = */ id,
                /* foreground = */ false
            )
        }.onFailure { Log.w(TAG, "Couldn't remove a download", it) }
    }

    private val Download.isKept get() = state != Download.STATE_FAILED && state != Download.STATE_REMOVING
}

/**
 * Como el `LeastRecentlyUsedCacheEvictor` de media3, pero lo que cumple [isKept] ni se borra ni cuenta para el
 * límite. Si no se puede saber qué hay que conservar, no borra nada.
 */
internal class KeepDownloadsEvictor(
    private val maxBytes: Long,
    private val isKept: () -> (String) -> Boolean
) : CacheEvictor {
    private val spans = TreeSet<CacheSpan>(compareBy<CacheSpan> { it.lastTouchTimestamp }.thenBy { it })
    private var isReady = false

    override fun requiresCacheSpanTouches() = true

    // Al arrancar llegan todos los trozos de golpe: hasta que no están, no se hace sitio.
    override fun onCacheInitialized() {
        isReady = true
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, needed = length, forKey = key)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        evict(cache)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        spans.remove(span)
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        spans.remove(oldSpan)
        spans.add(newSpan)
    }

    private fun evict(cache: Cache, needed: Long = 0L, forKey: String? = null) {
        if (!isReady) return
        val kept = runCatching(isKept)
            .onFailure { Log.w(TAG, "Couldn't read the downloads", it) }
            .getOrNull()
            ?: return
        if (forKey != null && kept(forKey)) return

        val disposable = spans.filterNot { kept(it.key) }
        var excess = disposable.sumOf { it.length } + needed - maxBytes
        for (span in disposable) {
            if (excess <= 0L) return
            cache.removeSpan(span)
            excess -= span.length
        }
    }
}

/**
 * Lleva la carpeta [from] a [to] sin copiar nada, y devuelve la que hay que usar. Si no se deja mover, se sigue en la
 * de siempre: mejor eso que empezar de cero.
 */
internal fun relocate(from: File, to: File): File = when {
    to.exists() -> to
    !from.exists() -> to.apply { mkdirs() }
    from.renameTo(to) -> to
    else -> from
}
