package app.vigroove.player

import app.vigroove.core.data.AppDirs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Actualiza yt-dlp sin republicar el AppImage.
 *
 * **Sin esto cada release nace caducada.** YouTube rompe la extracción cada pocas semanas y yt-dlp saca una
 * versión nueva; el AppImage es de solo lectura y su copia se queda congelada, así que la app dejaría de
 * reproducir sin más y la única salida sería publicar otro AppImage entero.
 *
 * El truco está en que se embebe el **zipapp** de yt-dlp y no el binario de 39 MB: aquí solo hay que bajar
 * **3 MB de Python**, porque el intérprete ya va dentro del AppImage. Con el binario esto habrían sido 39 MB
 * en cada actualización — y por eso el zipapp compensaba aunque solo ahorrara 9 MB de peso.
 *
 * Va a `~/.local/share/ViGroove/yt-dlp.pyz`, y el wrapper `usr/bin/yt-dlp` lo prefiere sobre el embebido si
 * está. Así el AppImage sigue siendo de solo lectura y no se toca nada de dentro.
 */
object YtDlpUpdater {
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)   // los assets de GitHub redirigen a su CDN
        .build()

    private const val API_LATEST = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val RELEASES = "https://github.com/yt-dlp/yt-dlp/releases/download"

    /** Donde el wrapper `usr/bin/yt-dlp` busca el zipapp actualizado. Los dos sitios tienen que coincidir. */
    val zipapp: File get() = File(AppDirs.data, "yt-dlp.pyz")

    sealed interface Result {
        data class Updated(val version: String) : Result
        data class AlreadyCurrent(val version: String) : Result
        data class Failed(val reason: String) : Result
    }

    /** La que se está usando ahora mismo: la actualizada si la hay, si no la del AppImage. */
    suspend fun installedVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            // Se acota la lectura con future+timeout y se mata el proceso: un yt-dlp corrupto que no cierre
            // stdout colgaba la corrutina para siempre y dejaba el subproceso huérfano.
            val process = ProcessBuilder(YtDlp.path, "--version").redirectErrorStream(true).start()
            val text = try {
                CompletableFuture.supplyAsync { process.inputStream.bufferedReader().readText() }
                    .get(15, TimeUnit.SECONDS)
            } finally {
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.killTree()
            }
            // Solo el token de versión (yyyy.mm.dd[.n]): con redirectErrorStream, un warning junto al número
            // hacía que el trim() nunca igualara al tag y se re-descargaran 3 MB en cada arranque.
            Regex("""\d{4}\.\d{2}\.\d{2}(\.\d+)?""").find(text)?.value
        }.getOrNull()
    }

    /**
     * Busca la última versión y la instala si es distinta de la que hay.
     *
     * Se descarga a un fichero aparte y se renombra al final: un corte de red a medias dejaría un `.pyz`
     * truncado, y el wrapper lo prefiere sobre el embebido — o sea que un fallo aquí **rompería yt-dlp**
     * hasta que alguien borrara el fichero a mano. Con el renombrado (atómico en el mismo sistema de
     * ficheros) o está entero o no está.
     */
    suspend fun update(): Result = withContext(Dispatchers.IO) {
        val latest = runCatching { latestVersion() }.getOrNull()
            ?: return@withContext Result.Failed("Couldn't reach GitHub to check for updates.")

        if (installedVersion() == latest) return@withContext Result.AlreadyCurrent(latest)

        // El hash sale de los SHA2-256SUMS que publica yt-dlp, no de lo que nos acabamos de bajar:
        // comprobar el hash de un fichero contra el hash de ese mismo fichero no verifica nada.
        val expected = runCatching { expectedSha256(latest) }.getOrNull()
            ?: return@withContext Result.Failed("Couldn't fetch the official checksums for $latest.")

        val bytes = runCatching { download("$RELEASES/$latest/yt-dlp") }.getOrNull()
            ?: return@withContext Result.Failed("Couldn't download yt-dlp $latest.")

        val actual = sha256(bytes)
        if (actual != expected) return@withContext Result.Failed(
            "The download didn't match yt-dlp's published checksum, so it was discarded."
        )

        runCatching {
            AppDirs.data.mkdirs()
            val partial = File(AppDirs.data, "yt-dlp.pyz.part")
            partial.writeBytes(bytes)
            partial.setExecutable(true)
            // Files.move con REPLACE_EXISTING: File.renameTo devuelve false en Windows si el destino ya existe
            // (POSIX sí reemplaza), así que a partir del 2º update fallaba SIEMPRE y dejaba el .part huérfano.
            runCatching {
                Files.move(
                    partial.toPath(), zipapp.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
                )
            }.onFailure {
                Files.move(partial.toPath(), zipapp.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.getOrElse { return@withContext Result.Failed("Couldn't write the update: ${it.message}") }

        YtDlpServer.reload()
        Result.Updated(latest)
    }

    /** Vuelve al yt-dlp que trae el AppImage: borrar el actualizado basta, el wrapper cae solo al de dentro. */
    fun revertToBundled(): Boolean {
        val deleted = zipapp.delete()
        YtDlpServer.reload()
        return deleted
    }

    private fun latestVersion(): String {
        val body = get(API_LATEST)
        // Sin parsear el JSON entero: solo hace falta el tag, y meter un modelo para un campo es pasarse.
        return Regex("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
            ?: error("no tag_name")
    }

    private fun expectedSha256(version: String): String {
        // Formato: "<sha256>  <nombre>" por línea. Interesa la del zipapp, que se llama `yt-dlp` a secas —
        // OJO: `yt-dlp_linux` y demás también acaban en ese texto, así que la coincidencia es EXACTA.
        val sums = get("$RELEASES/$version/SHA2-256SUMS")
        return sums.lineSequence()
            .mapNotNull { line -> line.trim().split(Regex("\\s+")).takeIf { it.size == 2 } }
            .firstOrNull { (_, name) -> name == "yt-dlp" }
            ?.first()
            ?: error("no hay línea para el zipapp en SHA2-256SUMS")
    }

    private fun get(url: String): String {
        val response = http.send(
            HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        check(response.statusCode() == 200) { "HTTP ${response.statusCode()} en $url" }
        return response.body()
    }

    private fun download(url: String): ByteArray {
        val response = http.send(
            HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(120)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray()
        )
        check(response.statusCode() == 200) { "HTTP ${response.statusCode()} en $url" }
        return response.body()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
