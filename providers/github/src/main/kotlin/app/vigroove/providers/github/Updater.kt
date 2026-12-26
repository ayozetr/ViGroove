package app.vigroove.providers.github

import app.vigroove.providers.github.models.Release
import app.vigroove.providers.github.requests.releases
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

private const val OWNER = "ayozetr"
private const val REPO = "ViGroove"
private const val DIGEST_PREFIX = "sha256:"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000

/** Una versión más nueva que la instalada, con el fichero que le toca a este dispositivo. */
data class AppUpdate(val version: String, val pageUrl: String, val asset: Release.Asset)

/**
 * La versión publicada más nueva que se puede instalar, o `null` si no hay ninguna.
 *
 * Los borradores y las betas se saltan. [matches] elige el fichero por su nombre: una versión que no lo trae
 * (p. ej. publicada solo para el escritorio) no cuenta como actualización.
 */
fun List<Release>.newestUpdate(isNewer: (tag: String) -> Boolean, matches: (fileName: String) -> Boolean) =
    filter { !it.draft && !it.preRelease && isNewer(it.tag) }
        .sortedByDescending { it.publishedAt }
        .firstNotNullOfOrNull { release ->
            release.assets
                .firstOrNull { it.state == Release.Asset.State.Uploaded && matches(it.name) }
                ?.let {
                    AppUpdate(
                        version = release.tag.removePrefix("v"),
                        pageUrl = release.frontendUrl.toString(),
                        asset = it
                    )
                }
        }

/**
 * Busca, descarga e instala una versión nueva. Lo único que cambia entre plataformas es [matches] (qué fichero
 * de la release es el suyo), [destination] (dónde se descarga) e [install].
 *
 * El estado vive aquí y no en la pantalla: salir de Ajustes no corta la descarga.
 */
class Updater(
    private val scope: CoroutineScope,
    private val isNewer: (tag: String) -> Boolean,
    private val matches: (fileName: String) -> Boolean,
    private val destination: (AppUpdate) -> File,
    private val install: suspend (File) -> Unit
) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data object CheckFailed : State
        data class Available(val update: AppUpdate) : State
        data class Downloading(val update: AppUpdate, val percent: Int) : State

        /** Descargada y entregada a [install]; en Linux falta reiniciar y en Android, que el usuario acepte. */
        data class Installed(val update: AppUpdate) : State
        data class InstallFailed(val update: AppUpdate) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    suspend fun find(): Result<AppUpdate?> =
        GitHub.releases(owner = OWNER, repo = REPO)
            ?.map { it.newestUpdate(isNewer = isNewer, matches = matches) }
            ?: Result.failure(CancellationException())

    fun check() {
        val current = _state.value
        if (current is State.Checking || current is State.Downloading || current is State.Installed) return

        _state.value = State.Checking
        scope.launch {
            _state.value = find().fold(
                onSuccess = { if (it == null) State.UpToDate else State.Available(it) },
                onFailure = {
                    it.printStackTrace()
                    State.CheckFailed
                }
            )
        }
    }

    fun downloadAndInstall(update: AppUpdate) {
        if (_state.value is State.Downloading) return

        _state.value = State.Downloading(update, percent = 0)
        scope.launch {
            _state.value = try {
                val file = destination(update)
                download(update.asset, file) { _state.value = State.Downloading(update, it) }
                install(file)
                State.Installed(update)
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                e.printStackTrace()
                State.InstallFailed(update)
            }
        }
    }

    /** El sistema ha rechazado la instalación, o el usuario ha dicho que no ([cancelled]). */
    fun onInstallRejected(cancelled: Boolean) {
        val update = (_state.value as? State.Installed)?.update ?: return
        _state.value = if (cancelled) State.Available(update) else State.InstallFailed(update)
    }
}

/** Descarga [asset] en [target]. Si algo falla, o el contenido no es el publicado, no deja ningún fichero. */
private suspend fun download(asset: Release.Asset, target: File, onProgress: (percent: Int) -> Unit) =
    withContext(Dispatchers.IO) {
        val connection = URI(asset.downloadUrl.toString()).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS

        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("HTTP ${connection.responseCode} for ${asset.name}")

            target.absoluteFile.parentFile?.mkdirs()
            connection.inputStream.use { input ->
                saveVerified(input, target, asset.digest, asset.size) {
                    ensureActive()
                    onProgress(it)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

/**
 * Copia [input] en [target] y comprueba que su SHA-256 es [digest]. Sin huella publicada no se instala nada:
 * lo que se descarga aquí se ejecuta.
 */
internal fun saveVerified(
    input: InputStream,
    target: File,
    digest: String?,
    size: Long,
    onProgress: (percent: Int) -> Unit = { }
) {
    val expected = digest
        ?.takeIf { it.startsWith(DIGEST_PREFIX) }
        ?.removePrefix(DIGEST_PREFIX)
        ?: throw IOException("The release doesn't publish a checksum for ${target.name}")

    val hash = MessageDigest.getInstance("SHA-256")
    var saved = false
    try {
        target.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            var lastPercent = -1
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                hash.update(buffer, 0, read)
                total += read

                val percent = if (size > 0) (total * 100 / size).toInt().coerceIn(0, 100) else 0
                if (percent != lastPercent) onProgress(percent)
                lastPercent = percent
            }
        }

        val actual = hash.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) throw IOException("${target.name} doesn't match its checksum")
        saved = true
    } finally {
        if (!saved) target.delete()
    }
}
