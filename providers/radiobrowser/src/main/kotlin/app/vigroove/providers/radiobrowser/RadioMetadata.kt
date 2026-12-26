package app.vigroove.providers.radiobrowser

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * Lee los metadatos ICY de un stream de radio: el nombre de la emisora y **lo que está sonando ahora**.
 *
 * Se hace a mano en vez de dejárselo al reproductor, y por el mismo motivo en las dos plataformas:
 * - **libVLC** (escritorio) recibe el stream con `Icy-MetaData` pero **no publica el título** de forma
 *   utilizable: comprobado con LOS40 (que sí manda `icy-metaint`), `Meta.NOW_PLAYING` llegaba siempre a
 *   `null` y `Meta.TITLE` devolvía el nombre del fichero de la URL.
 * - **ExoPlayer** (Android) solo emite `IcyInfo` si el `DataSource` pidió `Icy-MetaData: 1`, y el de la app
 *   va detrás de una cadena de resolvers y de caché que no manda esa cabecera.
 *
 * Leyendo el bloque ICY directamente, ese mismo stream da `StreamTitle='Karol G,Judeline,Rusowsky - Bby
 * wow'` a la primera. Por eso vive aquí, en un módulo JVM que consumen tanto `:app` como `composeApp`, y no
 * duplicado en cada una.
 *
 * El sondeo es puntual y barato: abre, lee hasta el primer bloque de metadatos y cierra. Son ~16 KB
 * (`icy-metaint` suele ser 16000), no un segundo stream permanente en paralelo.
 *
 * **No todas las emisoras lo mandan.** De cuatro probadas, tres traen `icy-metaint` y una no (Rumberos FM,
 * cuyo operador ni siquiera cambió el `icy-name` por defecto, "My Station name"). Cuando no hay, no hay:
 * se devuelve `null` y la interfaz enseña el nombre de la emisora, que es lo que se tenía antes.
 */
object RadioMetadata {

    /** Lo que anuncia una emisora sobre sí misma, para autocompletar al añadirla. */
    data class Probe(
        val reachable: Boolean,
        val isAudio: Boolean,
        val name: String? = null,
        val genre: String? = null
    )

    /**
     * `icy-name` genéricos que valen menos que el host de la URL: los pone el software de streaming por
     * defecto y el operador nunca los cambia. Comprobado en vivo con Rumberos FM.
     */
    private val genericNames = setOf(
        "my station name",
        "no name",
        "unnamed station",
        "unspecified name",
        "shoutcast server",
        "icecast server",
        "stream",
        "default"
    )

    private const val PROBE_TIMEOUT_MS = 8_000
    private const val META_TIMEOUT_MS = 12_000

    /** Máximo de audio a leer buscando el bloque de metadatos. Un `icy-metaint` normal son 16 KB. */
    private const val MAX_META_SCAN = 64 * 1024

    /** Una lista de reproducción son unas líneas; más que esto es que no lo era. */
    private const val MAX_PLAYLIST_BYTES = 64 * 1024

    private const val MAX_REDIRECTS = 5
    private val redirectCodes = setOf(301, 302, 303, 307, 308)

    /** Entrada de un `.pls`: `File1=http://…`. */
    private val plsEntry = Regex("""^File\d+\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)

    private val streamTitle = Regex("StreamTitle='(.*?)'(?:;|$)")

    /**
     * Comprueba una URL antes de guardarla: si responde y si es audio, y de paso saca nombre y género.
     *
     * Es informativo, **no un veto**: una emisora puede estar caída un rato y no por eso hay que impedir
     * añadirla. Quien decide es el usuario.
     */
    fun probe(url: String): Probe = runCatching {
        val conn = open(url, PROBE_TIMEOUT_MS)
        try {
            val type = conn.contentType.orEmpty().lowercase()
            val icyName = conn.getHeaderField("icy-name")?.trim()
            Probe(
                reachable = statusOf(conn) < 400,
                // Un servidor de radio a veces responde sin content-type; las cabeceras `icy-` ya delatan
                // que es audio, así que se aceptan como prueba.
                isAudio = type.startsWith("audio/") || type.contains("mpegurl") || icyName != null,
                name = icyName?.takeIf { it.isNotEmpty() && it.lowercase() !in genericNames },
                genre = conn.getHeaderField("icy-genre")?.trim()?.takeIf {
                    it.isNotEmpty() && !it.equals("various", ignoreCase = true)
                }
            )
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(Probe(reachable = false, isAudio = false))

    /**
     * "Artista - Título" de lo que suena ahora, o `null` si la emisora no manda metadatos.
     *
     * Bloqueante: llamar desde IO.
     */
    fun nowPlaying(url: String): String? = runCatching {
        val conn = open(url, META_TIMEOUT_MS)
        try {
            val metaint = conn.getHeaderField("icy-metaint")?.toIntOrNull()?.takeIf { it > 0 }
                ?: return null
            if (metaint > MAX_META_SCAN) return null
            conn.inputStream.use { input ->
                // Se descarta el bloque de audio previo: el metadato va justo detrás.
                var skipped = 0
                val buffer = ByteArray(8 * 1024)
                while (skipped < metaint) {
                    val read = input.read(buffer, 0, minOf(buffer.size, metaint - skipped))
                    if (read < 0) return null
                    skipped += read
                }
                // Un byte con la longitud del bloque, en unidades de 16. Cero = sin cambios desde el último.
                val length = (input.read().takeIf { it >= 0 } ?: return null) * 16
                if (length == 0) return null
                val meta = ByteArray(length)
                var got = 0
                while (got < length) {
                    val read = input.read(meta, got, length - got)
                    if (read < 0) break
                    got += read
                }
                parseStreamTitle(decodeIcy(meta.copyOf(got)))
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /**
     * Convierte una URL de **lista de reproducción** en la del stream que hay dentro.
     *
     * Muchas emisoras se publican como `.pls` o `.m3u`, que no son audio: son un fichero de texto con la
     * dirección real (a veces varias, por si un nodo se cae). Un reproductor no los entiende —ExoPlayer se
     * queja con `UnrecognizedInputFormatException`— y el usuario solo ve que "esa emisora no va", aunque la
     * URL sea perfectamente correcta.
     *
     * Se resuelve **al añadirla**, una sola vez, y se guarda ya el stream: hacerlo en cada reproducción
     * metería una petición de red extra antes de que empiece a sonar, en el coche y con datos móviles.
     *
     * `.m3u8` se deja en paz: eso es HLS, audio de verdad, y ExoPlayer lo reproduce él solo.
     *
     * Bloqueante: llamar desde IO. Si algo falla se devuelve la URL original, que es lo que el usuario
     * escribió: preferimos que la emisora falle a "arreglarla" hacia una dirección inventada.
     */
    fun resolvePlaylist(url: String): String {
        if (!looksLikePlaylist(url)) return url
        return runCatching {
            val conn = open(url, PROBE_TIMEOUT_MS)
            try {
                val body = conn.inputStream.use { readAtMost(it, MAX_PLAYLIST_BYTES) }
                firstStreamIn(String(body, Charsets.UTF_8)) ?: url
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(url)
    }

    /** Por extensión, ignorando `?query`. `.m3u8` NO cuenta: es HLS. */
    private fun looksLikePlaylist(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".pls") || path.endsWith(".m3u")
    }

    /**
     * Primera URL reproducible de un `.pls` (`File1=http://…`) o de un `.m3u` (una URL por línea, los
     * comentarios empiezan por `#`).
     */
    internal fun firstStreamIn(text: String): String? = text.removePrefix("\uFEFF").lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        // La URL pelada se mira ANTES que el `File1=`: muchas llevan un `=` dentro (`?token=…`), y partir por
        // él las descartaba.
        .map { line -> if (isHttp(line)) line else plsEntry.find(line)?.groupValues?.get(1).orEmpty() }
        .firstOrNull(::isHttp)

    private fun isHttp(url: String) =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /**
     * Hasta [limit] bytes de [input]. A mano porque `InputStream.readNBytes` no existe en Android hasta el 13,
     * y ahí fallaba en silencio: ninguna lista llegaba a resolverse.
     */
    internal fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var got = 0
        while (got < limit) {
            val read = input.read(buffer, got, limit - got)
            if (read < 0) break
            got += read
        }
        return buffer.copyOf(got)
    }

    /**
     * Texto de un bloque ICY. El protocolo no dice en qué codificación va: lo habitual hoy es UTF-8, pero
     * muchas emisoras siguen en Latin-1, y leído como UTF-8 cada tilde sale como un rombo.
     *
     * Se prueba UTF-8 en estricto porque un texto Latin-1 con tildes casi nunca es UTF-8 válido.
     */
    internal fun decodeIcy(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (expected: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }

    /** `StreamTitle='Artista - Título';` -> `Artista - Título`. */
    internal fun parseStreamTitle(raw: String): String? =
        streamTitle.find(raw.trimEnd('\u0000'))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Abre [url] siguiendo las redirecciones a mano: `HttpURLConnection` no sigue las que cambian de `http` a
     * `https`, y es justo lo que hacen las emisoras que se han pasado a HTTPS sin retirar la dirección vieja.
     */
    private fun open(url: String, timeout: Int): HttpURLConnection {
        var target = URI(url)
        repeat(MAX_REDIRECTS + 1) {
            val conn = connect(target, timeout)
            val location = if (statusOf(conn) in redirectCodes) conn.getHeaderField("Location") else null
            if (location == null) return conn
            conn.disconnect()
            target = target.resolve(location.trim())
        }
        throw IOException("Too many redirects")
    }

    /**
     * Código de la respuesta, o -1 si no la encabeza una línea HTTP: los SHOUTcast viejos contestan `ICY 200 OK`,
     * que Java devuelve como -1 y Android rechaza con una excepción. No por eso están caídos.
     */
    private fun statusOf(conn: HttpURLConnection): Int = try {
        conn.responseCode
    } catch (expected: ProtocolException) {
        -1
    }

    private fun connect(target: URI, timeout: Int): HttpURLConnection =
        (target.toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = timeout
            readTimeout = timeout
            // Sin este User-Agent hay servidores que cortan, y el `Icy-MetaData` es lo que hace que el
            // stream traiga los metadatos intercalados.
            setRequestProperty("User-Agent", "ViGroove/1.0")
            setRequestProperty("Icy-MetaData", "1")
        }
}
