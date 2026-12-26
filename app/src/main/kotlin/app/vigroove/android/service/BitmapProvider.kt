package app.vigroove.android.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import app.vigroove.android.utils.CoverArt
import app.vigroove.android.utils.CoverRequest
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BitmapProvider(
    private val getBitmapSize: () -> Int,
    private val getColor: (isDark: Boolean) -> Int,
    private val context: Context
) {
    @set:Synchronized
    var lastUri: Uri? = null
        private set

    @set:Synchronized
    private var lastBitmap: Bitmap? = null
        get() = field?.takeUnless { it.isRecycled }
        set(value) {
            field = value
            listener?.invoke(value)
        }

    /** De dónde sale la portada puesta, o `null` mientras no se sepa. */
    @Volatile
    var coverUrl: String? = null
        private set

    private var lastIsSystemInDarkMode = false
    @Volatile private var currentTask: Disposable? = null
    @Volatile private var loadJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val retryGate = RetryGate(RETRY_INTERVAL)

    private lateinit var defaultBitmap: Bitmap
    val bitmap get() = lastBitmap ?: defaultBitmap

    private var listener: ((Bitmap?) -> Unit)? = null

    init {
        setDefaultBitmap()
    }

    fun setDefaultBitmap(): Boolean {
        val isSystemInDarkMode = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        if (::defaultBitmap.isInitialized && isSystemInDarkMode == lastIsSystemInDarkMode) return false

        lastIsSystemInDarkMode = isSystemInDarkMode

        val size = getBitmapSize()
        defaultBitmap = createBitmap(size, size).applyCanvas {
            drawColor(getColor(isSystemInDarkMode))
        }
        // La anterior NO se recicla: la sesión y la notificación pueden tenerla puesta todavía, y mandarles un
        // bitmap reciclado tumba la app.

        return lastBitmap == null
    }

    fun load(
        request: CoverRequest?,
        onDone: (Bitmap) -> Unit = { }
    ) {
        val uri = request?.artworkUri?.toUri()
        if (lastUri == uri && !retryGate.shouldRetry(SystemClock.elapsedRealtime())) {
            listener?.invoke(lastBitmap)
            return
        }

        if (lastUri != uri) coverUrl = null
        lastUri = uri
        retryGate.reset()

        if (request == null || uri == null) {
            // También aquí hay que cancelar la resolución/carga en vuelo: si no, la portada del tema anterior
            // (aún resolviéndose) se pintaba encima al saltar a un tema sin artwork.
            loadJob?.cancel()
            currentTask?.dispose()
            lastBitmap = null
            onDone(bitmap)
            return
        }

        // Se cancela la resolución anterior (podía seguir bloqueada en la red de Deezer) y su request Coil,
        // para no apilar corrutinas al saltar de tema rápido.
        loadJob?.cancel()
        currentTask?.dispose()
        loadJob = scope.launch {
            val cover = CoverArt.forSong(request, getBitmapSize())
            if (lastUri != uri) return@launch // el tema cambió mientras resolvíamos la portada
            coverUrl = cover.url
            val data = cover.url?.toUri() ?: uri
            currentTask = context.applicationContext.imageLoader.enqueue(
                ImageRequest.Builder(context.applicationContext)
                    .data(data)
                    .allowHardware(false)
                    .listener(
                        onError = { _, _ ->
                            // Un fallo transitorio de red no debe dejar la canción sin portada para siempre,
                            // pero el reintento va con espera: `onDone` repinta la notificación, que vuelve
                            // a llamar a load(), y una portada rota se pedía en bucle toda la canción.
                            if (lastUri == uri) {
                                retryGate.onFailure(SystemClock.elapsedRealtime())
                                lastBitmap = null
                                onDone(bitmap)
                            }
                        },
                        onSuccess = { _, result ->
                            // Guarda igual que onError: el tema pudo cambiar mientras cargaba la imagen, así que
                            // no se pinta una portada obsoleta encima del tema actual.
                            if (lastUri == uri) {
                                // La que hay sirve, pero faltó preguntar por una mejor: se intenta luego.
                                if (!cover.settled) retryGate.onFailure(SystemClock.elapsedRealtime())
                                lastBitmap = result.image.run { toBitmap(width, height) }
                                onDone(bitmap)
                            }
                        }
                    )
                    .build()
            )
        }
    }

    fun setListener(callback: ((Bitmap?) -> Unit)?) {
        listener = callback
        listener?.invoke(lastBitmap)
    }

    private companion object {
        const val RETRY_INTERVAL = 30_000L
    }
}
