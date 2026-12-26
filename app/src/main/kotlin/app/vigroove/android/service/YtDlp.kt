package app.vigroove.android.service

import android.content.Context
import android.util.Log
import app.vigroove.android.BuildConfig
import app.vigroove.android.preferences.DataPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.time.Duration.Companion.days

private const val TAG = "YtDlp"
private const val TIMEOUT = 15_000

/**
 * Mantiene yt-dlp al día sin sacar otra versión de la app: YouTube cambia cada pocas semanas y el que va dentro del
 * APK deja de servir.
 *
 * Se baja el paquete oficial de PyPI, se comprueba su SHA-256 y se descomprime en una carpeta que Python mira antes
 * que la del APK. Es Python puro, así que no hay nada que instalar; y si no carga, se vuelve al del APK.
 */
@Suppress("InjectDispatcher")
class YtDlp(context: Context) {
    private val root = File(context.noBackupFilesDir, "yt-dlp")
    private val mutex = Mutex()

    /** El descargado, si es más nuevo que el del APK. */
    fun installed(): File? = root.listFiles()
        ?.filter { it.isDirectory && isNewerVersion(it.name, BuildConfig.YT_DLP_VERSION) }
        ?.maxWithOrNull { a, b -> compareVersions(a.name, b.name) }

    /** Borra los que ya no se usan. Solo antes de cargar ninguno: Python va leyendo de la carpeta sobre la marcha. */
    fun cleanUp() {
        val current = installed()
        root.listFiles()?.filter { it != current }?.forEach { it.deleteRecursively() }
    }

    /** Una vez al día como mucho, haya ido bien o no. */
    suspend fun updateIfStale() {
        val now = System.currentTimeMillis()
        if (now - DataPreferences.lastYtDlpCheck in 0 until 1.days.inWholeMilliseconds) return

        DataPreferences.lastYtDlpCheck = now
        runCatching { update() }.onFailure { Log.w(TAG, "Couldn't update yt-dlp", it) }
    }

    /** Devuelve la carpeta de la versión nueva, o `null` si ya se tiene la última. */
    suspend fun update(): File? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val release = parsePackage(fetch("https://pypi.org/pypi/yt-dlp/json").decodeToString())
            val current = installed()?.name ?: BuildConfig.YT_DLP_VERSION
            if (isNewerVersion(release.version, current)) install(release) else null
        }
    }

    internal fun install(release: PythonPackage): File {
        // La pareja exacta que pide esa versión: con otra, yt-dlp la ignora y deja de resolver YouTube.
        val ejsVersion = checkNotNull(release.ejsVersion) { "yt-dlp ${release.version} doesn't say which ejs it needs" }
        val ejs = parsePackage(fetch("https://pypi.org/pypi/yt-dlp-ejs/$ejsVersion/json").decodeToString())

        val partial = File(root, "partial").apply { deleteRecursively() }
        listOf(release, ejs).forEach { unpackWheel(fetchVerified(it), partial) }

        val target = File(root, release.version).apply { deleteRecursively() }
        if (!partial.renameTo(target)) throw IOException("Couldn't move ${partial.name} to ${target.name}")
        return target
    }

    private fun fetchVerified(release: PythonPackage) = fetch(release.url).also { bytes ->
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        if (!digest.equals(release.sha256, ignoreCase = true)) throw IOException("Wrong checksum for ${release.url}")
    }

    private fun fetch(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            if (connection.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("Unexpected response ${connection.responseCode} from $url")
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
}

internal data class PythonPackage(val version: String, val url: String, val sha256: String, val ejsVersion: String?)

private val json = Json { ignoreUnknownKeys = true }
private val EJS_REQUIREMENT = Regex("""^yt-dlp-ejs\s*==\s*([\w.]+)""")

/** Lo que hace falta de la respuesta de PyPI. */
internal fun parsePackage(text: String): PythonPackage {
    val response = json.decodeFromString<PyPiResponse>(text)
    val wheel = response.urls.first { it.type == "bdist_wheel" && it.url.startsWith("https://files.pythonhosted.org/") }

    return PythonPackage(
        version = response.info.version,
        url = wheel.url,
        sha256 = wheel.digests.sha256,
        ejsVersion = response.info.requirements?.firstNotNullOfOrNull { EJS_REQUIREMENT.find(it)?.groupValues?.get(1) }
    )
}

@Serializable
private data class PyPiResponse(val info: Info, val urls: List<Artifact>) {
    @Serializable
    data class Info(val version: String, @SerialName("requires_dist") val requirements: List<String>? = null)

    @Serializable
    data class Artifact(@SerialName("packagetype") val type: String, val url: String, val digests: Digests)

    @Serializable
    data class Digests(val sha256: String)
}

internal fun unpackWheel(wheel: ByteArray, target: File) = ZipInputStream(wheel.inputStream()).use { zip ->
    generateSequence(zip::getNextEntry).filterNot { it.isDirectory }.forEach { entry ->
        val file = File(target, entry.name)
        if (!file.canonicalPath.startsWith(target.canonicalPath + File.separator))
            throw IOException("${entry.name} is outside the package")

        file.parentFile?.mkdirs()
        file.outputStream().use { zip.copyTo(it) }
    }
}

// Por números: PyPI quita los ceros (2026.1.5) y yt-dlp los pone (2026.01.05).
internal fun compareVersions(a: String, b: String): Int {
    val left = a.versionParts()
    val right = b.versionParts()

    return (0 until maxOf(left.size, right.size))
        .map { left.getOrElse(it) { 0 }.compareTo(right.getOrElse(it) { 0 }) }
        .firstOrNull { it != 0 }
        ?: 0
}

internal fun isNewerVersion(version: String, than: String) = compareVersions(version, than) > 0

private fun String.versionParts() = split('.').map { it.toIntOrNull() ?: 0 }
