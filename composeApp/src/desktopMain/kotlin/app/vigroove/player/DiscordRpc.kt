package app.vigroove.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.URI
import java.net.UnixDomainSocketAddress
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SocketChannel
import java.util.UUID

/**
 * **Discord Rich Presence nativa** (sin librerías): se conecta al IPC local del cliente de Discord, hace el
 * handshake con el [clientId] y publica el tema en reproducción como actividad **"Listening"** con portada
 * (`large_image` = URL de la carátula), título/artista y **barra de progreso** (timestamps).
 *
 * El **protocolo es el mismo en todas las plataformas** (`[opcode int32 LE][longitud int32 LE][JSON UTF-8]`);
 * lo único que cambia es el transporte, abstraído en [Pipe]:
 *   · **Linux/Mac:** socket Unix en `$XDG_RUNTIME_DIR/discord-ipc-N` (incl. rutas de Flatpak/Snap).
 *   · **Windows:** named pipe `\\.\pipe\discord-ipc-N`. NO es otra API de Discord — es el MISMO IPC por otra
 *     clase de tubería; en Java un named pipe se abre como un fichero (`RandomAccessFile` en modo "rw").
 *
 * Es tolerante: si Discord no está abierto reintenta cada 15 s; si la tubería falla, se reconecta.
 */
object DiscordRpc {
    // Client ID de la aplicación "ViGroove" en el Discord Developer Portal (fijo para todos los usuarios).
    private const val CLIENT_ID = "1526678443121709287"
    private const val GITHUB_URL = "https://github.com/ayozetr/ViGroove"

    /** Nombre del art asset de esta app en el Discord Developer Portal. Tiene que existir ALLÍ, no aquí. */
    private const val SMALL_IMAGE_ASSET = "vigroove"

    private val isWindows =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    @Volatile private var pipe: Pipe? = null
    @Volatile private var running = false
    @Volatile private var jobScope: CoroutineScope? = null
    private val http = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(4)).build()
    // URL de portada → "mp:external/…" (o "" si falló). Acotada: ver `lruCache`.
    private val externalCache = lruCache<String, String>(maxSize = 200)
    @Volatile private var coverItemId: String? = null              // id del tema cuya portada ya está resuelta
    @Volatile private var coverLargeImage: String? = null          // "mp:external/…" listo (evita repetir Deezer en cada refresco/seek)
    @Volatile private var pendingSend = false                      // hay estado nuevo esperando a publicarse
    @Volatile private var forceImmediate = false                   // saltarse el intervalo mínimo en el próximo envío
    @Volatile private var lastSendAt = 0L                          // epoch del último SET_ACTIVITY realmente enviado
    // Intervalo mínimo entre envíos NO inmediatos (seeks/heartbeat) para respetar el límite de Discord (~5/20 s).
    // Los cambios de estado (play/pausa/tema) son inmediatos y se saltan esto. Como el ancla de la barra es
    // absoluta, en reproducción normal NO hace falta refrescar, así que apenas hay envíos y un seek entra al vuelo.
    private const val MIN_SEND_INTERVAL_MS = 2000L

    /**
     * Marca que hay que republicar. El programador único lo agrupa y garantiza el envío del ÚLTIMO estado.
     * [immediate] = cambio importante (play/pausa, cambio de tema): se salta el intervalo mínimo para reflejarlo
     * al instante (p. ej. quitar el contador al pausar sin esperar 4 s). Los seek/heartbeat NO son inmediatos.
     */
    private fun requestSend(immediate: Boolean = false) {
        pendingSend = true
        if (immediate) forceImmediate = true
    }

    @OptIn(FlowPreview::class)
    fun start(controller: PlayerController, scope: CoroutineScope) {
        // Cancela cualquier instancia previa antes de arrancar otra: al encender/apagar Discord rápido en
        // Ajustes, las coroutines viejas (dormidas en `delay`) despertaban con `running` de nuevo en true y NO
        // salían → quedaban duplicadas, y el bucle de conexión pisaba `pipe` sin cerrar el anterior (fuga).
        stop()
        running = true
        val js = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        jobScope = js

        // Mantiene la conexión (reintenta cada 15 s si Discord no está) y publica una vez al (re)conectar.
        js.launch(Dispatchers.IO) {
            while (isActive && running) {
                if (pipe == null) {
                    if (!runCatching { connect() }.getOrDefault(false)) { delay(15_000); continue }
                    requestSend()
                }
                delay(2_000)
            }
        }

        // PROGRAMADOR ÚNICO de envíos. Todos los disparadores (cambio de tema, play/pausa, seek, heartbeat) solo
        // marcan `pendingSend`; aquí se envía a lo sumo uno cada MIN_SEND_INTERVAL_MS y SIEMPRE con el estado más
        // reciente (flanco de bajada). Esto arregla que un seek final se perdiera y que Discord descartara ráfagas.
        js.launch(Dispatchers.IO) {
            while (isActive && running) {
                if (!pendingSend || pipe == null) { delay(150); continue }
                val since = System.currentTimeMillis() - lastSendAt
                if (!forceImmediate && since < MIN_SEND_INTERVAL_MS) { delay(MIN_SEND_INTERVAL_MS - since); continue }
                pendingSend = false
                forceImmediate = false
                sendActivity(controller)
                lastSendAt = System.currentTimeMillis()
            }
        }

        // Heartbeat de seguridad (30 s): el ancla de la barra es absoluta, así que Discord la mantiene sincronizada
        // sola mientras suena; esto solo re-ancla de vez en cuando por si hubo deriva (un stall de red) o se perdió
        // un frame. Espaciado para no robar "vía libre" a los seeks. En PAUSA no marca nada (la tarjeta está oculta).
        js.launch(Dispatchers.IO) {
            while (isActive && running) {
                delay(30_000)
                if (controller.isPlaying.value) requestSend()
            }
        }

        // Cambios de tema/estado (play/pausa)/duración. `debounce`: al cambiar de canción llegan varias señales
        // seguidas y la posición tarda un instante en asentarse en 0; esperamos a la última para pedir el envío
        // ya con datos coherentes del tema nuevo, evitando el "pico" de barra llena en la transición.
        js.launch(Dispatchers.IO) {
            combine(controller.currentItem, controller.isPlaying, controller.durationMs) { item, playing, _ ->
                item to playing
            }.debounce(300).collect { requestSend(immediate = true) }
        }

        // Detecta SEEK (el usuario arrastra la barra). La posición no va en el `combine` de arriba porque cambia
        // sin parar durante la reproducción normal; comparamos la posición nueva con la ESPERADA según el tiempo
        // real transcurrido: un avance normal coincide, un salto grande = seek → pide reanclar la barra.
        js.launch(Dispatchers.IO) {
            var lastPos = -1L
            var lastWall = 0L
            controller.positionMs.collect { pos ->
                val now = System.currentTimeMillis()
                if (lastPos >= 0) {
                    val expected = lastPos + (now - lastWall)
                    if (kotlin.math.abs(pos - expected) > 1500 && controller.isPlaying.value) requestSend()
                }
                lastPos = pos
                lastWall = now
            }
        }
    }

    fun stop() {
        running = false
        pendingSend = false
        forceImmediate = false
        jobScope?.cancel()
        jobScope = null
        pipe?.close()
        pipe = null
    }

    // ---- Conexión ----
    private fun connect(): Boolean {
        val p = openPipe() ?: return false
        // Espera READY CON LÍMITE: si algo aceptó la conexión pero no responde (un `discord-ipc-N` viejo, un
        // proceso ajeno ocupando esa ruta, un Discord medio muerto), `readFrame` —lectura bloqueante del
        // pipe— colgaría este hilo para siempre. Se lee en un future y, si no llega en 5 s, se cierra el pipe
        // (lo que desbloquea la lectura) y se reintentará más tarde.
        val frame = try {
            send(p, 0, """{"v":1,"client_id":"$CLIENT_ID"}""") // handshake
            java.util.concurrent.CompletableFuture
                .supplyAsync { readFrame(p) }
                .get(5, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) {
            p.close()
            return false
        }
        // `running`: si lo han apagado mientras se esperaba a READY, `stop()` ya pasó y nadie cerraría esta.
        if (frame == null || !running) { p.close(); return false }
        pipe = p
        return true
    }

    private fun openPipe(): Pipe? = if (isWindows) openWindowsPipe() else openUnixPipe()

    private fun openUnixPipe(): Pipe? {
        val runtime = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() } ?: "/run/user/1000"
        val bases = listOf(
            runtime,
            "$runtime/app/com.discordapp.Discord", // Flatpak
            "$runtime/snap.discord",               // Snap
            "/tmp"
        )
        for (base in bases) for (i in 0..9) {
            val path = File(base, "discord-ipc-$i")
            if (!path.exists()) continue
            val ch = runCatching {
                SocketChannel.open(StandardProtocolFamily.UNIX).apply {
                    connect(UnixDomainSocketAddress.of(path.toPath()))
                }
            }.getOrNull()
            if (ch != null) return UnixPipe(ch)
        }
        return null
    }

    /**
     * Windows: los sockets Unix no existen; Discord expone el IPC como named pipes numerados del 0 al 9 (uno
     * por cliente abierto). `RandomAccessFile(..., "rw")` los abre como si fueran ficheros — es la vía estándar
     * en la JVM — y si Discord no está, la ruta no existe y el `runCatching` deja probar el siguiente.
     */
    private fun openWindowsPipe(): Pipe? {
        for (i in 0..9) {
            val raf = runCatching { RandomAccessFile("""\\.\pipe\discord-ipc-$i""", "rw") }.getOrNull()
                ?: continue
            return WindowsPipe(raf)
        }
        return null
    }

    // ---- Publicación de la actividad ----
    private suspend fun sendActivity(controller: PlayerController) {
        val p = pipe ?: return
        // Snapshot COHERENTE de todo el estado en un mismo instante, ANTES de las llamadas HTTP lentas de la
        // portada. Así `item`, `pos` y `dur` pertenecen al mismo tema (sin mezclar el anterior con el nuevo en
        // un cambio de canción) y el ancla temporal queda ligada a ESTA lectura de la posición.
        val item = controller.currentItem.value
        val playing = controller.isPlaying.value
        val pos = controller.positionMs.value
        val dur = controller.durationMs.value
        // Ancla ABSOLUTA (epoch): Discord calcula el transcurrido como `ahora - start`, así que da igual cuánto
        // tarden luego las peticiones HTTP; la barra no se desfasa por ese retraso.
        val startAnchor = System.currentTimeMillis() - pos
        // PAUSA (o sin tema) → se limpia la presencia (activity:null). Motivo: Discord NO permite una tarjeta
        // persistente sin un contador propio (lo genera desde `created_at` y sube sin parar, da igual el tipo de
        // actividad y da igual que no le mandes timestamps). Antes de dejar un contador absurdo (8 min en un tema
        // de 3), se oculta la tarjeta mientras está pausado; reaparece con la barra y el minuto real al reanudar.
        val json = if (item == null || !playing) {
            """{"cmd":"SET_ACTIVITY","args":{"pid":${pid()},"activity":null},"nonce":"${UUID.randomUUID()}"}"""
        } else {
            val details = jsonEscape((item.title ?: "").take(128))
            val state = jsonEscape((item.artist ?: "").take(128))
            // Portada hi-res de Deezer (nítida) para el tema; cae en la de YouTube si no hay match. Discord no
            // renderiza URLs directas: se convierten a un asset "mp:external/…" (como Music Presence).
            // Cacheada por tema: en refrescos/seek del mismo tema NO se vuelve a consultar a Deezer.
            val largeImage = if (coverItemId == item.id) coverLargeImage else {
                // Discord solo entiende URLs públicas: la carátula de un fichero local (`file:…`) no puede
                // leerla, está en TU disco. Pero descartarla y ya dejaba un agujero absurdo: los locales
                // **con** carátula incrustada salían SIN portada, y los que no la tenían sí (esos ya caían
                // a Deezer por `forItem`). Justo al revés de lo esperable.
                //
                // Así que cuando la portada es local, se busca una equivalente pública por artista+título.
                // Es la misma vía que ya usaban los locales sin carátula, solo que ahora también entran los
                // que sí la tienen. Si Deezer no la encuentra, el tema sale sin portada, como antes.
                val cover = (CoverArt.forItem(item.id, item.artist, item.title, item.artworkUrl) ?: item.artworkUrl)
                    ?.let { if (it.startsWith("file:")) CoverArt.highRes(item.artist, item.title) else it }
                (cover?.takeIf { it.isNotBlank() }?.let { externalAsset(it) ?: it }).also {
                    coverLargeImage = it
                    coverItemId = item.id
                }
            }
            // "Listening" (type 2) + start & end → Discord dibuja la barra 01:10 —— 03:25. Aquí siempre suena
            // (la rama de pausa se limpió arriba); la guarda `pos in [0, dur)` evita el "pico" de barra llena en
            // la transición de tema (pos ≈ dur, valor viejo): en ese caso no se manda barra hasta el refresco.
            val timestamps = if (dur > 0 && pos in 0 until dur) {
                ""","timestamps":{"start":$startAnchor,"end":${startAnchor + dur}}"""
            } else ""
            val assets = buildString {
                append(""","assets":{""")
                if (largeImage != null) append(""""large_image":"${jsonEscape(largeImage)}",""")
                // `small_image` NO es una URL: es el **nombre** de un asset subido al Discord Developer Portal
                // (Rich Presence → Art Assets) de esta CLIENT_ID. Si el nombre no existe, Discord no dibuja
                // nada y **no da ningún error** — simplemente no sale el icono.
                //
                // Aquí ponía "icon_good", que no existe en nuestra app: el único asset subido se llama
                // `vigroove`. Comprobado contra la lista real que sirve
                // `GET /api/v9/oauth2/applications/$CLIENT_ID/assets`, que es pública — usarla si algún día
                // vuelve a desaparecer el icono, en vez de adivinar.
                append(""""small_image":"$SMALL_IMAGE_ASSET","small_text":"ViGroove"""")
                append("}")
            }
            // Botón clicable bajo la actividad: quien vea tu perfil puede ir a ViGroove (su repositorio).
            val buttons = ""","buttons":[{"label":"Listen on ViGroove","url":"$GITHUB_URL"}]"""
            """{"cmd":"SET_ACTIVITY","args":{"pid":${pid()},"activity":{"type":2,"details":"$details","state":"$state"$timestamps$assets$buttons}},"nonce":"${UUID.randomUUID()}"}"""
        }
        if (runCatching { send(p, 1, json) }.isFailure) { p.close(); pipe = null; return }
        // Se lee y descarta la respuesta de Discord a este SET_ACTIVITY: si no, su buffer de recepción se llena
        // en sesiones largas (~208 KB) y Discord se estanca. Lectura acotada con future+timeout (readFrame es
        // bloqueante); null/EOF/timeout = pipe muerto → cerrar para reconectar. Se hace AQUÍ, en el emisor, y no
        // en un lector aparte: así no hay lectura y escritura concurrentes sobre el mismo pipe (delicado en el
        // RandomAccessFile de Windows).
        val reply = runCatching {
            java.util.concurrent.CompletableFuture
                .supplyAsync { readFrame(p) }
                .get(3, java.util.concurrent.TimeUnit.SECONDS)
        }
        if (reply.isFailure || reply.getOrNull() == null) { p.close(); pipe = null }
    }

    // ---- Trama IPC ----
    // El framing (opcode + longitud en little-endian, luego el JSON) es idéntico en socket Unix y named pipe;
    // por eso `send`/`readFrame` hablan con [Pipe] y no saben de qué transporte cuelgan.
    private fun send(pipe: Pipe, opcode: Int, data: String) {
        val bytes = data.toByteArray(Charsets.UTF_8)
        val frame = ByteBuffer.allocate(8 + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
        frame.putInt(opcode); frame.putInt(bytes.size); frame.put(bytes)
        pipe.write(frame.array())
    }

    private fun readFrame(pipe: Pipe): String? = runCatching {
        val header = ByteArray(8)
        if (!pipe.readFully(header)) return@runCatching null
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.int /* opcode */; val len = bb.int
        val body = ByteArray(len)
        if (!pipe.readFully(body)) return@runCatching null
        String(body, Charsets.UTF_8)
    }.getOrNull()

    /**
     * Transporte del IPC de Discord. El framing es común; esto solo abstrae "escribe estos bytes" / "léeme
     * exactamente estos bytes" para no duplicar `send`/`readFrame` por plataforma.
     */
    private interface Pipe {
        fun write(bytes: ByteArray)
        /** Lee EXACTAMENTE `buf.size` bytes; `false` si la tubería se cierra antes (EOF). */
        fun readFully(buf: ByteArray): Boolean
        fun close()
    }

    /** Linux/Mac: socket Unix bloqueante. Es el transporte de siempre, ahora tras la interfaz. */
    private class UnixPipe(private val ch: SocketChannel) : Pipe {
        override fun write(bytes: ByteArray) {
            val buf = ByteBuffer.wrap(bytes)
            while (buf.hasRemaining()) ch.write(buf)
        }
        override fun readFully(buf: ByteArray): Boolean {
            val bb = ByteBuffer.wrap(buf)
            while (bb.hasRemaining()) if (ch.read(bb) < 0) return false
            return true
        }
        override fun close() { runCatching { ch.close() } }
    }

    /**
     * Windows: named pipe abierto como fichero. `RandomAccessFile.write` va directo al descriptor (sin buffer
     * intermedio, así que no hay que hacer flush) y `readFully(ByteArray)` ya lee exactamente lo pedido o lanza
     * `EOFException` — que aquí se traduce a `false` para que `readFrame` trate el corte como desconexión.
     */
    private class WindowsPipe(private val raf: RandomAccessFile) : Pipe {
        override fun write(bytes: ByteArray) = raf.write(bytes)
        override fun readFully(buf: ByteArray): Boolean =
            runCatching { raf.readFully(buf); true }.getOrDefault(false)
        override fun close() { runCatching { raf.close() } }
    }

    private fun pid(): Long = ProcessHandle.current().pid()

    /**
     * Convierte una URL de portada externa en un asset `mp:external/…` que Discord SÍ muestra en la Rich
     * Presence (las URLs directas no se renderizan). Cachea el resultado por URL. Es el mecanismo de Music Presence.
     */
    private fun externalAsset(url: String): String? {
        externalCache[url]?.let { return it.ifEmpty { null } }
        val resolved = runCatching {
            val body = """{"urls":["${jsonEscape(url)}"]}"""
            val req = HttpRequest.newBuilder()
                .uri(URI.create("https://discord.com/api/v9/applications/$CLIENT_ID/external-assets"))
                .header("Content-Type", "application/json")
                .timeout(java.time.Duration.ofSeconds(4))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()
            val resp = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() in 200..299) {
                Regex(""""external_asset_path"\s*:\s*"([^"]+)"""").find(resp.body())?.groupValues?.get(1)?.let { "mp:$it" }
            } else null
        }.getOrNull()
        externalCache[url] = resolved ?: ""
        return resolved
    }

    private fun jsonEscape(s: String): String = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }
}
