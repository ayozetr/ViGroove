package app.vigroove.android.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import app.vigroove.android.Database
import app.vigroove.android.utils.CoverArt
import app.vigroove.core.data.isRadio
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
        uri: Uri?,
        artist: String? = null,
        title: String? = null,
        mediaId: String? = null,
        onDone: (Bitmap) -> Unit = { }
    ) {
        if (lastUri == uri && !retryGate.shouldRetry(SystemClock.elapsedRealtime())) {
            listener?.invoke(lastBitmap)
            return
        }

        lastUri = uri
        retryGate.reset()

        if (uri == null) {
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
        // Se resuelve la mejor portada con CoverArt (mismo orden que el player): la propia del tema si es
        // reescalable, luego la del álbum del tema (como el escritorio), y Deezer por artista+título como
        // último recurso. El álbum se busca en la BD dentro de esta corrutina de IO (no en el hilo UI).
        // Solo se consulta a Deezer si la portada es remota (http/https); las locales se quedan con la suya.
        loadJob = scope.launch {
            val album = mediaId?.let { runCatching { Database.albumOfSong(it) }.getOrNull() }
            val resolved = CoverArt.resolve(
                artworkUri = uri.toString(),
                artist = artist,
                title = title,
                size = getBitmapSize(),
                albumTitle = album?.title,
                albumArtist = album?.authorsText ?: artist,
                // Para una radio la portada YA viene resuelta por `RadioNowPlaying` a partir del título
                // ICY, que es quien sabe partir "Artista - Título". Volver a buscarla aquí mandaría a
                // Deezer el nombre de la emisora como artista y el texto ICY entero como título, una
                // consulta que no acierta y que además cuesta una petición por canción.
                allowRemoteLookup = uri.scheme?.startsWith("http") == true &&
                    mediaId?.isRadio() != true
            )
            val data = resolved?.toUri() ?: uri
            if (lastUri != uri) return@launch // el tema cambió mientras resolvíamos la portada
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
