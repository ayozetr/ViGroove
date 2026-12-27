package app.vigroove.player

import app.vigroove.core.data.AppDirs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/** Dónde está el audio de una canción. */
internal data class FoundAudio(val url: String, val format: String?, val size: Long) {
    /** Si no es el mismo archivo, no se puede empezar con uno y seguir con el otro. */
    fun isSameFile(other: FoundAudio) = format == other.format && size == other.size
}

/**
 * yt-dlp, siempre encendido (`resources/python/server.py`): arrancarlo para cada canción cuesta más de dos segundos.
 * Todas las funciones bloquean y lanzan [IOException] si algo va mal.
 */
internal object YtDlpServer {
    private class Running(val process: Process) {
        val answers = ConcurrentHashMap<Long, CompletableFuture<JsonObject>>()
    }

    private var running: Running? = null
    private var stopped = false
    private val requests = AtomicLong()

    /** Deja listo lo que necesitan todas las canciones, para que la primera no lo espere. */
    fun prepare() {
        ask("prepare", seconds = 90)
    }

    /** El principio de la canción, en menos de un segundo. YouTube corta el resto. */
    fun findStart(videoId: String) = ask("start", seconds = 20) { put("video", videoId) }.toAudio()

    /** La canción entera: tarda varios segundos. */
    fun findWhole(videoId: String) = ask("whole", seconds = 60) { put("video", videoId) }.toAudio()

    /** Descarga la canción en [folder] como `<id>.<extensión>`. */
    fun save(videoId: String, folder: File) {
        ask("save", seconds = 600) {
            put("video", videoId)
            put("folder", folder.absolutePath)
        }
    }

    /** Lo siguiente que se pida lo hará un yt-dlp recién cargado. El de ahora se va al acabar lo que tenga a medias. */
    fun reload() = synchronized(this) {
        running?.let { runCatching { it.process.outputStream.close() } }
        running = null
    }

    /** Al cerrar la app. */
    fun stop() = synchronized(this) {
        stopped = true
        running?.process?.killTree()
        running = null
    }

    private fun ask(
        command: String,
        seconds: Long,
        arguments: JsonObjectBuilder.() -> Unit = {}
    ): JsonObject {
        val id = requests.incrementAndGet()
        val answer = CompletableFuture<JsonObject>()
        val request = buildJsonObject {
            put("command", command)
            put("request", id)
            arguments()
        }
        val server = synchronized(this) {
            val server = running?.takeIf { it.process.isAlive } ?: start().also { running = it }
            server.answers[id] = answer
            server.process.outputStream.apply {
                write("$request\n".toByteArray())
                flush()
            }
            server
        }
        // Puede haberse cerrado entre medias, cuando ya nadie mira las respuestas pendientes.
        if (!server.process.isAlive) answer.completeExceptionally(IOException("yt-dlp se ha cerrado"))
        try {
            val result = answer.get(seconds, TimeUnit.SECONDS)
            result["error"]?.let { throw IOException(it.jsonPrimitive.contentOrNull) }
            return result
        } catch (e: ExecutionException) {
            throw IOException(e)
        } catch (e: TimeoutException) {
            throw IOException("yt-dlp no contesta", e)
        } finally {
            server.answers.remove(id)
        }
    }

    private fun start(): Running {
        if (stopped) throw IOException("La app se está cerrando")
        val scripts = File(AppDirs.cache, "python").apply { mkdirs() }
        listOf("server.py", "download.py").forEach { name ->
            val script = checkNotNull(javaClass.getResourceAsStream("/python/$name")) { "Falta $name" }
            script.use { File(scripts, name).writeBytes(it.readBytes()) }
        }
        val process = ProcessBuilder(
            YtDlp.python,
            File(scripts, "server.py").absolutePath,
            YtDlpUpdater.zipapp.takeIf { it.isFile }?.absolutePath.orEmpty(),
            YtDlp.zipapp?.absolutePath.orEmpty(),
            YtDlp.quickJs?.absolutePath.orEmpty(),
            File(AppDirs.cache, "yt-dlp").absolutePath
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()

        return Running(process).also { server ->
            Thread({ readAnswers(server) }, "yt-dlp").apply { isDaemon = true }.start()
        }
    }

    private fun readAnswers(server: Running) {
        runCatching {
            server.process.inputStream.bufferedReader().forEachLine { line ->
                val answer = Json.parseToJsonElement(line).jsonObject
                val id = (answer["request"] as? JsonPrimitive)?.longOrNull
                server.answers[id ?: return@forEachLine]?.complete(answer)
            }
        }
        server.process.killTree()
        server.answers.values.forEach { it.completeExceptionally(IOException("yt-dlp se ha cerrado")) }
    }

    private fun JsonObject.toAudio() = FoundAudio(
        url = this["url"]?.jsonPrimitive?.contentOrNull ?: throw IOException("yt-dlp no ha dado el audio"),
        format = this["format_id"]?.jsonPrimitive?.contentOrNull,
        size = this["filesize"]?.jsonPrimitive?.longOrNull ?: throw IOException("yt-dlp no ha dado el tamaño")
    )
}
