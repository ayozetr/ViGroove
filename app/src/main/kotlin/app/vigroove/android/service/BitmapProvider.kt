package app.vigroove.android.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import app.vigroove.android.utils.CoverArt
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    private var lastIsSystemInDarkMode = false
    private var currentTask: Disposable? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private lateinit var defaultBitmap: Bitmap
    val bitmap get() = lastBitmap ?: defaultBitmap

    private var listener: ((Bitmap?) -> Unit)? = null

    init {
        setDefaultBitmap()
    }

    fun setDefaultBitmap(): Boolean {
        val isSystemInDarkMode = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        var oldBitmap: Bitmap? = null
        if (::defaultBitmap.isInitialized) {
            if (isSystemInDarkMode == lastIsSystemInDarkMode) return false
            oldBitmap = defaultBitmap
        }

        lastIsSystemInDarkMode = isSystemInDarkMode

        val size = getBitmapSize()
        defaultBitmap = createBitmap(size, size).applyCanvas {
            drawColor(getColor(isSystemInDarkMode))
        }
        oldBitmap?.recycle()

        return lastBitmap == null
    }

    fun load(
        uri: Uri?,
        artist: String? = null,
        title: String? = null,
        onDone: (Bitmap) -> Unit = { }
    ) {
        if (lastUri == uri) {
            listener?.invoke(lastBitmap)
            return
        }

        lastUri = uri

        if (uri == null) {
            lastBitmap = null
            onDone(bitmap)
            return
        }

        currentTask?.dispose()
        // Se resuelve la mejor portada con CoverArt (mismo orden que el player): la propia del tema si es
        // reescalable, y Deezer solo si es una miniatura cruda no reescalable. Solo se consulta a Deezer si
        // la portada es remota (http/https); las locales (content/file) se quedan con la suya.
        scope.launch {
            val resolved = CoverArt.resolve(
                artworkUri = uri.toString(),
                artist = artist,
                title = title,
                size = getBitmapSize(),
                allowRemoteLookup = uri.scheme?.startsWith("http") == true
            )
            val data = resolved?.toUri() ?: uri
            if (lastUri != uri) return@launch // el tema cambió mientras resolvíamos la portada
            currentTask = context.applicationContext.imageLoader.enqueue(
                ImageRequest.Builder(context.applicationContext)
                    .data(data)
                    .allowHardware(false)
                    .listener(
                        onError = { _, _ ->
                            lastBitmap = null
                            onDone(bitmap)
                        },
                        onSuccess = { _, result ->
                            lastBitmap = result.image.run { toBitmap(width, height) }
                            onDone(bitmap)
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
}
