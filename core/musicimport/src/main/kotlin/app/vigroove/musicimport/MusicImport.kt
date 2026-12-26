package app.vigroove.musicimport

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

/**
 * **Import de playlists desde otras plataformas, sin cuenta ni API key.**
 *
 * Resuelve una URL de Spotify/Deezer a una lista de temas ([ImportInfo]) usando solo endpoints
 * públicos. El audio NUNCA se toma de esas plataformas: solo sus *metadatos*; luego
 * [TrackMatcher] busca el equivalente en YouTube Music y ViGroove reproduce/guarda ese.
 */
enum class MusicSource { Spotify, Deezer, Apple, Tidal, Amazon }

/** Un tema tal y como lo describe la plataforma de origen (metadatos, sin audio). */
data class ImportedTrack(
    val title: String,
    val artists: String,
    val durationMs: Long? = null,
    val album: String? = null,
    val coverUrl: String? = null
)

/** Resultado de resolver una URL: la colección + sus temas. */
data class ImportInfo(
    val source: MusicSource,
    val kind: String, // track | album | playlist
    val name: String,
    val subtitle: String?,
    val coverUrl: String?,
    val tracks: List<ImportedTrack>,
    /** true si la plataforma tenía más temas de los que se pudieron leer (tope de paginación). */
    val truncated: Boolean = false
)

class MusicImportException(message: String) : RuntimeException(message)

/**
 * Scraper de las seis plataformas de música soportadas.
 *
 * Las supresiones son deliberadas y van juntas a propósito: esto lee HTML y JSON de servicios ajenos que
 * cambian sin avisar, así que **cada `catch` genérico es la política**, no un descuido — si una fuente
 * responde algo inesperado, ese formato se descarta y se sigue con el siguiente, nunca se tumba el import
 * entero. Y el tamaño viene de que hay un resolver por plataforma con sus ayudantes: partirlo por partirlo
 * repartiría en seis ficheros lo que se lee mejor junto.
 */
@Suppress(
    "TooManyFunctions",
    "CyclomaticComplexMethod",
    "TooGenericExceptionCaught",
    "SwallowedException"
)
object MusicImport {
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    // Ktor (CIO) en vez de java.net.http, que no existe en Android. Sigue el redirect (NORMAL) y no lanza
    // por status != 2xx (expectSuccess=false): el manejo de códigos se hace en httpGet, como antes.
    private val http: HttpClient by lazy {
        HttpClient(CIO) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 20_000
            }
            followRedirects = true
            expectSuccess = false
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Patrones ANCLADOS al inicio y con la marca como HOST (no en cualquier parte de la cadena): así
    // una URL tipo `http://169.254.169.254/open.spotify.com/...` no se detecta (ni se descarga).
    private val SPOTIFY_RE = Regex(
        """^(?:https?://)?(?:open\.spotify\.com/(?:intl-[a-z-]+/)?|spotify:)(track|album|playlist)[/:]([A-Za-z0-9]+)""",
        RegexOption.IGNORE_CASE
    )
    private val DEEZER_RE = Regex(
        """^(?:https?://)?(?:www\.)?deezer\.com/(?:[a-z]{2}/)?(track|album|playlist)/(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val APPLE_RE = Regex(
        """^(?:https?://)?(?:[\w-]+\.)*music\.apple\.com/(?:([a-z]{2})/)?(album|song|playlist)/[^/]+/(pl\.[\w-]+|\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val APPLE_TRACK_RE = Regex("""[?&]i=(\d+)""")
    private val TIDAL_RE = Regex(
        """^(?:https?://)?(?:tidal\.com|embed\.tidal\.com|listen\.tidal\.com)/(?:browse/)?(track|album|playlist)s?/([\w-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val AMAZON_RE = Regex(
        """^(?:https?://)?music\.amazon\.[a-z]{2,3}(?:\.[a-z]{2})?/(albums|tracks|playlists|user-playlists)/([A-Z0-9.]+)""",
        RegexOption.IGNORE_CASE
    )
    private val NEXT_DATA_RE = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val SERIALIZED_RE = Regex(
        """<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val OG_TITLE_RE = Regex("""<meta property="og:title" content="([^"]*)"""")
    private val OG_IMAGE_RE = Regex("""<meta property="og:image" content="([^"]*)"""")
    private val TAGS_RE = Regex("""<[^>]+>""")

    /** La plataforma de una URL, o `null` si no es de ninguna soportada. */
    fun detectSource(url: String): MusicSource? = when {
        SPOTIFY_RE.containsMatchIn(url) -> MusicSource.Spotify
        DEEZER_RE.containsMatchIn(url) -> MusicSource.Deezer
        APPLE_RE.containsMatchIn(url) -> MusicSource.Apple
        TIDAL_RE.containsMatchIn(url) -> MusicSource.Tidal
        AMAZON_RE.containsMatchIn(url) -> MusicSource.Amazon
        else -> null
    }

    fun isSupported(url: String) = detectSource(url) != null

    /**
     * La URL lista para descargar: siempre con esquema y siempre HTTPS.
     *
     * Los patrones aceptan enlaces pegados sin `https://`, pero la página de Apple se pide con la URL tal
     * cual, y sin esquema el cliente la toma por una ruta relativa y la busca en localhost.
     */
    internal fun canonicalUrl(url: String): String {
        val trimmed = url.trim()
        return when {
            trimmed.startsWith("spotify:", ignoreCase = true) -> trimmed
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring("http://".length)
            else -> "https://$trimmed"
        }
    }

    /** Resuelve la URL a su lista de temas. **Bloqueante**: llamar desde `Dispatchers.IO`. */
    fun resolve(url: String): ImportInfo = canonicalUrl(url).let { u ->
        when (detectSource(u)) {
            MusicSource.Spotify -> resolveSpotify(u)

            MusicSource.Deezer -> resolveDeezer(u)

            MusicSource.Apple -> resolveApple(u)

            MusicSource.Tidal -> resolveTidal(u)

            MusicSource.Amazon -> resolveAmazon(u)

            null -> throw MusicImportException(
                "Unsupported link. Paste a Spotify, Deezer, Apple Music, TIDAL or Amazon Music link."
            )
        }
    }

    /** Quita las etiquetas HTML de un fragmento y decodifica las entidades. */
    private fun stripTags(fragment: String): String =
        TAGS_RE.replace(fragment, "").let { unescapeHtml(it) }.trim()

    private fun unescapeHtml(s: String): String = s
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&nbsp;", " ")

    /** "4:36" / "1:02:03" → milisegundos. Rechaza dígitos raros (superíndices) que romperían el parseo. */
    private fun mmssToMs(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.isEmpty() || parts.any { p -> p.isEmpty() || p.any { !it.isDigit() } }) return null
        var secs = 0L
        for (p in parts) secs = secs * 60 + (p.toLongOrNull() ?: return null)
        return secs * 1000
    }

    // ---------------- HTTP ----------------

    // Bloqueante a propósito (runBlocking): todo MusicImport es síncrono y se invoca desde Dispatchers.IO,
    // así que se mantiene la firma en vez de propagar `suspend` por todo el scraping. Ktor GET + body.
    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String = runBlocking {
        // El cuerpo se lee dentro del `try`: la conexión también se puede cortar a mitad de la página.
        val (status, body) = try {
            val resp = http.get(url) {
                header("User-Agent", USER_AGENT)
                headers.forEach { (k, v) -> header(k, v) }
            }
            resp.status.value to resp.bodyAsText()
        } catch (e: Exception) {
            throw MusicImportException("Could not reach the music service: ${e.message}")
        }
        if (status !in 200..299) throw MusicImportException("The music service answered $status.")
        body
    }

    private fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
        try {
            json.parseToJsonElement(httpGet(url, headers))
        } catch (e: MusicImportException) {
            throw e
        } catch (e: Exception) {
            throw MusicImportException("Unexpected response from the music service.")
        }

    // ---------------- Helpers de JSON ----------------

    private fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
    private fun JsonElement?.arr(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray
    private fun JsonElement?.prim(key: String): JsonPrimitive? =
        ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonElement?.str(key: String): String? = prim(key)?.content?.takeIf { it.isNotEmpty() }
    private fun JsonElement?.long(key: String): Long? = prim(key)?.content?.toLongOrNull()
    private fun JsonElement?.bool(key: String): Boolean = prim(key)?.content?.toBooleanStrictOrNull() ?: false

    // ---------------- Spotify (embed público + token anónimo) ----------------

    /**
     * Busca una clave en el JSON del embed (el token anónimo va anidado y en sitio variable).
     * Acotado en profundidad y anchura como en el original, para no recorrer el árbol entero.
     */
    private fun findKey(el: JsonElement?, key: String, depth: Int = 0): String? {
        if (depth > 7 || el == null) return null
        when (el) {
            is JsonObject -> for ((k, v) in el) {
                if (k == key && v is JsonPrimitive && v !is JsonNull && v.content.isNotEmpty()) return v.content
                findKey(v, key, depth + 1)?.let { return it }
            }

            is JsonArray -> for (v in el.take(5)) findKey(v, key, depth + 1)?.let { return it }

            else -> {}
        }
        return null
    }

    private fun spCover(entity: JsonObject?): String? {
        (entity.obj("visualIdentity").arr("image"))?.lastOrNull()?.str("url")?.let { return it }
        return (entity.obj("coverArt").arr("sources"))?.lastOrNull()?.str("url")
    }

    private fun spYear(entity: JsonObject?): String? {
        val rd = (entity as? JsonObject)?.get("releaseDate")
        val text = when (rd) {
            is JsonObject -> rd.str("isoString") ?: rd.str("year")
            is JsonPrimitive -> if (rd is JsonNull) null else rd.content
            else -> null
        }
        return text?.takeIf { it.length >= 4 }?.take(4)
    }

    /** Tracks vía la Web API real de Spotify usando el token anónimo scrapeado. Falla en blando. */
    private fun spApiTracks(kind: String, sid: String, token: String): List<JsonElement>? = try {
        val base = if (kind == "playlist") "playlists" else "albums"
        val items = mutableListOf<JsonElement>()
        var offset = 0
        while (offset < 2000) {
            val page = getJson(
                "https://api.spotify.com/v1/$base/$sid/tracks?limit=50&offset=$offset",
                mapOf("Authorization" to "Bearer $token")
            )
            val pageItems = page.arr("items").orEmpty()
            items += pageItems
            if (pageItems.isEmpty() || page.prim("next") == null) break
            offset += pageItems.size
        }
        items.ifEmpty { null }
    } catch (e: Exception) {
        null // sin token válido / API caída → se usa la tracklist del embed
    }

    private fun spTrackFromApi(item: JsonElement, kind: String, albumEntity: JsonObject?): ImportedTrack? {
        val track = if (kind == "playlist") item.obj("track") else item as? JsonObject
        val name = track.str("name") ?: return null
        val album = track.obj("album")
        val artists = track.arr("artists").orEmpty().mapNotNull { it.str("name") }.joinToString(", ")
        val isPlaylist = kind == "playlist"
        return ImportedTrack(
            title = name,
            artists = artists,
            durationMs = track.long("duration_ms"),
            album = if (isPlaylist) album.str("name") else albumEntity.str("name"),
            coverUrl = if (isPlaylist) album.arr("images")?.firstOrNull()?.str("url") else spCover(albumEntity)
        )
    }

    private fun resolveSpotify(url: String): ImportInfo {
        val m = SPOTIFY_RE.find(url) ?: throw MusicImportException("Not a recognised Spotify URL.")
        val kind = m.groupValues[1].lowercase()
        val sid = m.groupValues[2]

        val html = httpGet("https://open.spotify.com/embed/$kind/$sid")
        val blob = NEXT_DATA_RE.find(html)?.groupValues?.get(1)
            ?: throw MusicImportException("Spotify's embed page changed shape.")
        val data = try {
            json.parseToJsonElement(blob)
        } catch (e: Exception) {
            throw MusicImportException("Could not parse the Spotify metadata.")
        }
        val entity = data.obj("props").obj("pageProps").obj("state").obj("data").obj("entity")
            ?: throw MusicImportException("Could not parse the Spotify metadata.")
        val cover = spCover(entity)

        if (kind == "track") {
            val track = ImportedTrack(
                title = entity.str("name") ?: entity.str("title").orEmpty(),
                artists = entity.arr("artists").orEmpty().mapNotNull { it.str("name") }.joinToString(", "),
                durationMs = entity.long("duration"),
                coverUrl = cover
            )
            return ImportInfo(MusicSource.Spotify, "track", track.title, track.artists, cover, listOf(track))
        }

        // Con token: la Web API real (nombres de álbum y portadas por tema). Sin él: la tracklist del embed.
        val token = findKey(data, "accessToken")
        val apiItems = token?.let { spApiTracks(kind, sid, it) }
        val isAlbum = kind == "album"
        val tracks: List<ImportedTrack>
        val truncated: Boolean
        if (apiItems != null) {
            tracks = apiItems.mapNotNull { spTrackFromApi(it, kind, entity) }
            truncated = apiItems.size >= 2000
        } else {
            val albumName = if (isAlbum) entity.str("name") else null
            tracks = entity.arr("trackList").orEmpty().mapNotNull { item ->
                val title = item.str("title") ?: return@mapNotNull null
                ImportedTrack(
                    title = title,
                    artists = item.str("subtitle").orEmpty(),
                    durationMs = item.long("duration"),
                    album = albumName,
                    // Un álbum comparte portada; en una playlist cada tema tiene la suya y el embed no la trae.
                    coverUrl = if (isAlbum) cover else null
                )
            }
            truncated = tracks.size >= 100
        }

        val subtitle = if (kind == "playlist") entity.str("subtitle") else tracks.firstOrNull()?.artists
        return ImportInfo(
            source = MusicSource.Spotify,
            kind = kind,
            name = entity.str("name") ?: entity.str("title").orEmpty(),
            subtitle = subtitle,
            coverUrl = cover,
            tracks = tracks,
            truncated = truncated
        )
    }

    // ---------------- Deezer (API pública, sin clave) ----------------

    // La API keyless limita ráfagas (~50 peticiones / 5 s → "Quota limit exceeded"). Se estrangula.
    private const val DEEZER_MIN_INTERVAL_MS = 120L
    private val deezerGate = Any()
    private var deezerNextAt = 0L

    private fun deezerJson(url: String): JsonElement {
        // Solo se siguen URLs de la propia API (el campo `next` viene de la respuesta).
        if (!url.startsWith("https://api.deezer.com/")) throw MusicImportException("Unexpected Deezer URL.")
        // Se reserva un "slot" temporal bajo el lock (solo aritmética) y se duerme FUERA de él. Así el gate
        // no queda bloqueado mientras un hilo espera su turno: el espaciado entre peticiones sigue siendo
        // DEEZER_MIN_INTERVAL_MS, pero varios hilos pueden estar esperando su slot a la vez.
        val slot: Long
        synchronized(deezerGate) {
            slot = maxOf(System.currentTimeMillis(), deezerNextAt)
            deezerNextAt = slot + DEEZER_MIN_INTERVAL_MS
        }
        val wait = slot - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        return getJson(url)
    }

    private fun deezerTrack(item: JsonElement, albumName: String?, cover: String?): ImportedTrack? {
        val title = item.str("title") ?: return null
        val album = item.obj("album")
        val durationSecs = item.long("duration") // Deezer da segundos
        return ImportedTrack(
            title = title,
            artists = item.obj("artist").str("name").orEmpty(),
            durationMs = durationSecs?.takeIf { it > 0 }?.times(1000),
            album = albumName ?: album.str("title"),
            coverUrl = cover ?: album.str("cover_xl") ?: album.str("cover_big")
        )
    }

    private fun resolveDeezer(url: String): ImportInfo {
        val m = DEEZER_RE.find(url) ?: throw MusicImportException("Not a recognised Deezer URL.")
        val kind = m.groupValues[1].lowercase()
        val did = m.groupValues[2]
        val data = deezerJson("https://api.deezer.com/$kind/$did")
        if (data !is JsonObject || data["error"] != null) throw MusicImportException(
            "Deezer couldn't resolve that URL."
        )

        var cover = data.str("cover_xl") ?: data.str("picture_xl") ?: data.str("cover_big")
        if (kind == "track") {
            val album = data.obj("album")
            cover = cover ?: album.str("cover_xl") ?: album.str("cover_big")
            val track = deezerTrack(data, album.str("title"), cover)
                ?: throw MusicImportException("Deezer returned no track.")
            return ImportInfo(MusicSource.Deezer, "track", track.title, track.artists, cover, listOf(track))
        }

        val name = data.str("title").orEmpty()
        val isAlbum = kind == "album"
        val subtitle = if (isAlbum) data.obj("artist").str("name") else data.obj("creator").str("name")
        val items = mutableListOf<JsonElement>()
        items += data.obj("tracks").arr("data").orEmpty()
        var next = data.obj("tracks").str("next")
        // La API de Deezer devuelve sus errores (cuota excedida, sobre todo) con **HTTP 200** y un objeto
        // `error` en el cuerpo. El guard de arriba solo cubre la PRIMERA petición: aquí `arr("data")` daba
        // null, `next` también, y el bucle salía tan tranquilo con `truncated = false` — una playlist de 400
        // temas importaba los 100 primeros y la UI no avisaba de nada. Ahora un error corta el bucle y la
        // lista queda marcada como incompleta, que es lo que de verdad ha pasado.
        var failed = false
        while (next != null && items.size < 2000) {
            val page = deezerJson(next)
            if (page !is JsonObject || page["error"] != null) {
                failed = true
                break
            }
            items += page.arr("data").orEmpty()
            next = page.str("next")
        }
        // Una playlist mezcla álbumes → cada tema conserva su portada; un álbum comparte una sola.
        val trackCover = if (isAlbum) cover else null
        val tracks = items.mapNotNull { deezerTrack(it, if (isAlbum) name else null, trackCover) }
        return ImportInfo(
            source = MusicSource.Deezer,
            kind = kind,
            name = name,
            subtitle = subtitle,
            coverUrl = cover,
            tracks = tracks,
            truncated = next != null || failed
        )
    }

    /**
     * Rellena duración/portada que la fuente no dio, buscando el tema en la API keyless de Deezer.
     * Lo necesita sobre todo **Amazon** (su embed no trae duraciones): sin duración, la señal de tiempo
     * del matcher queda neutra y las puntuaciones se inflan. Es "mejor esfuerzo": si falla, no toca nada.
     */
    private val EXPLICIT_TAG_RE = Regex("""\s*\[explicit]\s*""", RegexOption.IGNORE_CASE)
    private val PARENS_RE = Regex("""\s*\([^)]*\)\s*""")
    private val CREDIT_SPLIT_RE = Regex("""\s*(?:,|&|/|\bfeat\.?\b|\bft\.?\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)

    /** Título "limpio" para buscar entre servicios: sin "[Explicit]" ni paréntesis de versión. */
    private fun normTitle(title: String) = PARENS_RE.replace(EXPLICIT_TAG_RE.replace(title, " "), " ").trim()

    private fun deezerEnrich(tracks: List<ImportedTrack>): List<ImportedTrack> = tracks.map { t ->
        if (t.durationMs != null && t.coverUrl != null) return@map t
        // Cascada: de la búsqueda más precisa a la más laxa. Amazon marca los títulos con "[Explicit]" y
        // acredita "A feat. B", cosas que hunden la búsqueda exacta de Deezer — por eso los últimos intentos
        // van con el título limpio y solo el artista principal.
        val primary = CREDIT_SPLIT_RE.split(t.artists).firstOrNull()?.trim().orEmpty().ifEmpty { t.artists }
        val clean = normTitle(t.title)
        val queries = listOf(
            """artist:"${t.artists}" track:"${t.title}"""",
            "${t.artists} ${t.title}".trim(),
            """artist:"$primary" track:"$clean"""",
            "$primary $clean".trim()
        ).distinct()
        val found = queries.firstNotNullOfOrNull { q ->
            runCatching {
                deezerJson("https://api.deezer.com/search/track?limit=1&q=${URLEncoder.encode(q, "UTF-8")}")
                    .arr("data")?.firstOrNull()
            }.getOrNull()
        } ?: return@map t
        // Se verifica que el resultado de Deezer es REALMENTE el mismo tema antes de fiarse de su duración:
        // `limit=1` puede devolver otra versión (cover/remix/edit) y esa duración errónea degradaba
        // TrackMatcher.timeMatch, rechazando el candidato correcto de YouTube. Si no cuadra, se deja intacto.
        val titleScore = TextSimilarity.fuzzyRatio(
            TextSimilarity.slug(clean),
            TextSimilarity.slug(normTitle(found.str("title").orEmpty()))
        )
        val artistScore = TextSimilarity.fuzzyRatio(
            TextSimilarity.slug(primary),
            TextSimilarity.slug(found.obj("artist").str("name").orEmpty())
        )
        if (titleScore < 80 || artistScore < 70) return@map t
        t.copy(
            durationMs = t.durationMs ?: found.long("duration")?.takeIf { it > 0 }?.times(1000),
            coverUrl = t.coverUrl ?: found.obj("album").str("cover_xl") ?: found.obj("album").str("cover_big")
        )
    }

    // ---------------- Apple Music (iTunes Lookup API, sin clave) ----------------

    private fun appleTrack(item: JsonElement, albumName: String?): ImportedTrack? {
        val name = item.str("trackName") ?: return null
        return ImportedTrack(
            title = name,
            artists = item.str("artistName").orEmpty(),
            durationMs = item.long("trackTimeMillis"),
            album = albumName ?: item.str("collectionName"),
            coverUrl = item.str("artworkUrl100")?.replace("100x100bb", "600x600bb")
        )
    }

    /** La carátula de Apple viene como plantilla (`{w}x{h}{c}.{f}`): se resuelve a una URL concreta. */
    private fun appleArtUrl(artwork: JsonElement?, size: Int = 600): String? {
        val box = (artwork as? JsonObject)?.let { (it["dictionary"] as? JsonObject) ?: it }
        val url = box.str("url") ?: return null
        return Regex("""\{[^}]*}""").replace(
            url.replace("{w}", "$size").replace("{h}", "$size").replace("{c}", "bb").replace("{f}", "jpg"),
            ""
        )
    }

    /** Recolecta los nodos que parecen canciones (artista + título + duración) del JSON de la página. */
    private fun walkAppleSongs(el: JsonElement?, out: MutableList<JsonObject>) {
        when (el) {
            is JsonObject -> {
                if (el.containsKey("artistName") && el.containsKey("title") &&
                    (el["duration"] as? JsonPrimitive)?.content?.toLongOrNull() != null
                ) out += el
                el.values.forEach { walkAppleSongs(it, out) }
            }

            is JsonArray -> el.forEach { walkAppleSongs(it, out) }

            else -> {}
        }
    }

    /** Las playlists de Apple no están en la Lookup API: su tracklist va incrustada en la página pública. */
    private fun resolveApplePlaylist(url: String): ImportInfo {
        val html = httpGet(url)
        val blob = SERIALIZED_RE.find(html)?.groupValues?.get(1)
            ?: throw MusicImportException("Could not read the Apple Music playlist page.")
        val data = try {
            json.parseToJsonElement(blob)
        } catch (e: Exception) {
            throw MusicImportException("Could not parse the Apple Music playlist data.")
        }
        val songs = mutableListOf<JsonObject>()
        walkAppleSongs(data, songs)
        if (songs.isEmpty()) throw MusicImportException("The Apple Music playlist exposed no tracks.")

        val tracks = songs.map { s ->
            ImportedTrack(
                title = s.str("title").orEmpty().trim(),
                artists = s.str("artistName").orEmpty().trim(),
                durationMs = s.long("duration"),
                coverUrl = appleArtUrl(s["artwork"])
            )
        }
        val name = OG_TITLE_RE.find(html)?.groupValues?.get(1)
            ?.let { unescapeHtml(it) }
            ?.replace(Regex("""\s+(?:en|on)\s+Apple Music$"""), "")?.trim()
            ?: "Apple Music"
        val cover = OG_IMAGE_RE.find(html)?.groupValues?.get(1)?.let { unescapeHtml(it) }
            ?: tracks.firstOrNull()?.coverUrl
        return ImportInfo(MusicSource.Apple, "playlist", name, null, cover, tracks)
    }

    private fun resolveApple(url: String): ImportInfo {
        val m = APPLE_RE.find(url) ?: throw MusicImportException("Not a recognised Apple Music URL.")
        val country = (m.groupValues[1].ifEmpty { "us" }).lowercase()
        val kind = m.groupValues[2].lowercase()
        val appleId = m.groupValues[3]
        if (kind == "playlist") return resolveApplePlaylist(url)

        fun singleTrack(item: JsonElement?): ImportInfo {
            val track = item?.let { appleTrack(it, null) }
                ?: throw MusicImportException("Apple Music returned no track.")
            return ImportInfo(MusicSource.Apple, "track", track.title, track.artists, track.coverUrl, listOf(track))
        }

        // Un tema suelto dentro de una URL de álbum (?i=trackId).
        APPLE_TRACK_RE.find(url)?.let { tm ->
            val data = getJson("https://itunes.apple.com/lookup?id=${tm.groupValues[1]}&country=$country")
            val results = data.arr("results").orEmpty()
            return singleTrack(results.firstOrNull { it.str("wrapperType") == "track" })
        }

        val data = getJson("https://itunes.apple.com/lookup?id=$appleId&country=$country&entity=song")
        val results = data.arr("results").orEmpty()
        val collection = results.firstOrNull { it.str("wrapperType") == "collection" }
            // Una URL /song/<id> resuelve a un tema, no a un álbum.
            ?: return singleTrack(results.firstOrNull { it.str("wrapperType") == "track" })

        val name = collection.str("collectionName").orEmpty()
        val cover = collection.str("artworkUrl100")?.replace("100x100bb", "600x600bb")
        val tracks = results.filter { it.str("wrapperType") == "track" }.mapNotNull { appleTrack(it, name) }
        return ImportInfo(MusicSource.Apple, "album", name, collection.str("artistName"), cover, tracks)
    }

    // ---------------- TIDAL (scrape del embed público) ----------------

    private val TIDAL_ITEM_RE = Regex("""<list-item\b.*?</list-item>""", RegexOption.DOT_MATCHES_ALL)
    private fun tidalSlot(slot: String) =
        Regex("""<(?:span|time) slot="$slot"[^>]*>(.*?)</(?:span|time)>""", RegexOption.DOT_MATCHES_ALL)

    /**
     * TIDAL anida varios artistas como etiquetas hermanas dentro del mismo slot
     * (`<a>Latto</a><a>21 Savage</a>`): quitar etiquetas a lo bruto los pegaría ("Latto21 Savage").
     */
    private fun joinArtists(fragment: String): String = fragment
        .split(Regex("""</[^>]+>"""))
        .map { stripTags(it) }
        .filter { it.isNotEmpty() && it !in listOf(",", "&", "/") }
        .distinct()
        .joinToString(", ")

    private fun resolveTidal(url: String): ImportInfo {
        val m = TIDAL_RE.find(url) ?: throw MusicImportException("Not a recognised TIDAL URL.")
        val kind = m.groupValues[1].lowercase()
        val tid = m.groupValues[2]
        val html = httpGet("https://embed.tidal.com/${kind}s/$tid?countryCode=US")

        // El embed trae la tracklist pero no las etiquetas og; la página normal da
        // el título ("Artista - Álbum") y la portada.
        // Si la página normal no carga, NO se sigue como si nada: de ahí sale el artista del álbum
        // (`og:title` = "Artista - Álbum") y el embed no lo trae por tema. Con la cadena vacía, los temas
        // quedaban con `artists = ""`, el matcher puntuaba el artista a 0 y **rechazaba todos los
        // candidatos**: el import terminaba con 0 coincidencias y sin decir por qué. Mejor fallar claro.
        val page = runCatching { httpGet("https://tidal.com/$kind/$tid") }
            .getOrElse { throw MusicImportException("Couldn't read the TIDAL page for this $kind.") }
        var ogArtist: String? = null
        var ogName: String? = null
        OG_TITLE_RE.find(page)?.groupValues?.get(1)?.let { unescapeHtml(it) }?.let { text ->
            if (" - " in text) {
                ogArtist = text.substringBefore(" - ").trim()
                ogName = text.substringAfter(" - ").trim()
            } else ogName = text.trim()
        }
        val cover = OG_IMAGE_RE.find(page)?.groupValues?.get(1)?.let { unescapeHtml(it) }

        val titleRe = tidalSlot("title")
        val artistRe = tidalSlot("artist")
        val durationRe = tidalSlot("duration")
        val isAlbum = kind == "album"
        var tracks = TIDAL_ITEM_RE.findAll(html).mapNotNull { block ->
            val frag = block.value
            val title = titleRe.find(frag)?.groupValues?.get(1)?.let { stripTags(it) }?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            // En un ÁLBUM el artista por tema viene vacío (lo comparten): se usa el del álbum.
            val artist = artistRe.find(frag)?.groupValues?.get(1)?.let { joinArtists(it) }.orEmpty()
            ImportedTrack(
                title = title,
                artists = artist.ifEmpty { ogArtist.orEmpty() },
                durationMs = durationRe.find(frag)?.groupValues?.get(1)?.let { mmssToMs(stripTags(it)) },
                album = if (isAlbum) ogName else null,
                coverUrl = if (isAlbum) cover else null
            )
        }.toList()

        // URL de un tema suelto: el embed no trae list-items; se arma con el og:title de la página normal.
        if (kind == "track" && tracks.isEmpty() && ogName != null) {
            tracks = listOf(ImportedTrack(title = ogName!!, artists = ogArtist.orEmpty(), coverUrl = cover))
        }
        if (tracks.isEmpty()) throw MusicImportException("Could not read the TIDAL tracklist.")
        // En playlists el embed no trae portada por tema: se rellena desde Deezer.
        if (kind == "playlist") tracks = deezerEnrich(tracks)

        if (kind == "track") return ImportInfo(
            MusicSource.Tidal,
            "track",
            tracks[0].title,
            tracks[0].artists,
            cover,
            tracks.take(1)
        )
        return ImportInfo(
            source = MusicSource.Tidal,
            kind = kind,
            name = ogName ?: "TIDAL",
            subtitle = if (isAlbum) ogArtist else null,
            coverUrl = cover,
            tracks = tracks
        )
    }

    // ---------------- Amazon Music (scrape del embed público) ----------------

    private val AMZ_ITEM_RE = Regex("""<li class="trackItem.*?</li>""", RegexOption.DOT_MATCHES_ALL)
    private val AMZ_TITLE_RE = Regex(
        """class="trackListTitle[^"]*"[^>]*>(?:<a[^>]*>)?([^<]+)""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val AMZ_ARTIST_RE = Regex(
        """class="trackListArtist[^"]*"[^>]*>(?:<a[^>]*>)?([^<]+)""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val AMZ_HEADER_IMG_RE = Regex("""headerImg[^>]*><img[^>]*\bsrc="([^"]+)"""")
    private val AMZ_TRACK_IMG_RE = Regex("""imageBackground[^>]*background-image:\s*url\(['"]?([^'")]+)""")
    private val TITLE_TAG_RE = Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)

    // Amazon sirve una variante con tamaño ("..._SY240_.jpg"); se quita el token para la original.
    private val AMZ_SIZE_TOKEN_RE = Regex("""\._[^./]+_\.""")

    private fun amzFullSize(url: String) = AMZ_SIZE_TOKEN_RE.replace(url, ".")

    private fun resolveAmazon(url: String): ImportInfo {
        val m = AMAZON_RE.find(url) ?: throw MusicImportException("Not a recognised Amazon Music URL.")
        val asin = m.groupValues[2]
        val tld = Regex("""music\.amazon\.([a-z.]+?)/""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1) ?: "com"
        // El embed deja texto pegado a las etiquetas: se compacta para que los regex enganchen.
        val html = httpGet("https://music.amazon.$tld/embed/$asin").replace(Regex(""">\s+<"""), "><")

        val headerCover = AMZ_HEADER_IMG_RE.find(html)?.groupValues?.get(1)?.let { amzFullSize(unescapeHtml(it)) }
        var tracks = AMZ_ITEM_RE.findAll(html).mapNotNull { block ->
            val frag = block.value
            val title = AMZ_TITLE_RE.find(frag)?.groupValues?.get(1)?.let { unescapeHtml(it).trim() }
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            ImportedTrack(
                title = title,
                artists = AMZ_ARTIST_RE.find(frag)?.groupValues?.get(1)?.let { unescapeHtml(it).trim() }.orEmpty(),
                // El embed de Amazon NO trae duraciones: las rellena Deezer más abajo.
                durationMs = null,
                coverUrl = AMZ_TRACK_IMG_RE.find(frag)?.groupValues?.get(1)?.let { amzFullSize(unescapeHtml(it)) }
            )
        }.toList()
        if (tracks.isEmpty()) throw MusicImportException("Could not read the Amazon Music tracklist.")

        // Título de la página, quitando el prefijo localizado ("Álbum: …" / "Playlist: …").
        val name = TITLE_TAG_RE.find(html)?.groupValues?.get(1)?.let { unescapeHtml(it).trim() }
            ?.replace(
                Regex("""^(?:Álbum|Album|Playlist|Lista|Pista|Canción|Song|Track)\s*:\s*""", RegexOption.IGNORE_CASE),
                ""
            )
            ?.substringBefore(" | ")?.trim()
            .orEmpty().ifEmpty { "Amazon Music" }

        // Sin duraciones el matcher pierde su señal de tiempo → se enriquece siempre desde Deezer.
        tracks = deezerEnrich(tracks)
        val amazonKind = m.groupValues[1].lowercase()
        val kind = when {
            amazonKind.startsWith("track") -> "track"
            amazonKind.startsWith("album") -> "album"
            else -> "playlist"
        }
        return ImportInfo(MusicSource.Amazon, kind, name, null, headerCover, tracks)
    }
}
