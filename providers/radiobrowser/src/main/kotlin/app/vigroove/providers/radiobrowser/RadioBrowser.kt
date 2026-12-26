package app.vigroove.providers.radiobrowser

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Directorio comunitario de emisoras de **Radio Browser** (`api.radio-browser.info`).
 *
 * Sin clave ni registro, JSON, y su servidor es AGPL-3.0. Su política pide dos cosas que aquí se cumplen:
 * mandar un User-Agent identificable, y avisar de cada reproducción con [reportPlay], que es como cuentan
 * la popularidad de una emisora.
 *
 * El servicio son varios mirrors detrás de un DNS round-robin, así que se apunta a `all.api…` y **no** a un
 * `de1.` concreto: los mirrors van y vienen.
 */
object RadioBrowser {
    private const val USER_AGENT = "ViGroove/1.0"

    /** Cuántas emisoras devuelve una búsqueda antes de filtrar. Se pide de más porque el filtro descarta. */
    private const val RAW_LIMIT = 60

    /** Nombre más largo que esto = spam. Ver [looksLikeSpam]. */
    private const val MAX_SENSIBLE_NAME = 70

    /** Emisoras del mismo host que se admiten en una búsqueda. Ver [clean]. */
    private const val MAX_PER_HOST = 2

    /**
     * Alojamientos compartidos: ahí emiten cadenas que no tienen nada que ver entre sí, así que el tope por host
     * no se les aplica. Con él, de todas las que usan StreamTheWorld (la SER, LOS40, Dial…) solo salían dos.
     */
    private val sharedHosts = listOf(
        "streamtheworld.com", "flumotion.com", "zeno.fm", "radio.co", "radiojar.com", "streamguys1.com",
        "shoutcast.com", "akamaized.net", "cloudfront.net", "infomaniak.ch"
    )

    private val httpClient by lazy {
        HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }

            install(HttpTimeout) {
                connectTimeoutMillis = 8_000
                requestTimeoutMillis = 20_000
                socketTimeoutMillis = 15_000
            }

            defaultRequest {
                url("https://all.api.radio-browser.info")
                accept(ContentType.Application.Json)
                header("User-Agent", USER_AGENT)
            }

            expectSuccess = true
        }
    }

    /** Una emisora del directorio, con solo lo que la app usa. */
    @Serializable
    data class Station(
        @SerialName("stationuuid") val uuid: String = "",
        val name: String = "",
        @SerialName("url_resolved") val url: String = "",
        val favicon: String = "",
        val tags: String = "",
        @SerialName("countrycode") val countryCode: String = "",
        val codec: String = "",
        val bitrate: Int = 0
    )

    /**
     * Busca emisoras por nombre.
     *
     * [countryCode] importa más de lo que parece: **sin acotar país, el directorio devuelve homónimas de
     * medio mundo**. Comprobado en vivo — "Radio 3" trae una polaca, "Radio 5" una holandesa y "7FM" una
     * libanesa, y las tres suenan perfectamente sin ser la que buscabas.
     *
     * `hidebroken` deja fuera las que el propio directorio sabe caídas, y el orden por `clickcount` pone
     * primero las que la gente usa de verdad.
     */
    suspend fun search(name: String, countryCode: String? = null): List<Station> {
        val query = name.trim()
        if (query.isEmpty()) return emptyList()
        return httpClient.get("/json/stations/search") {
            parameter("name", query)
            countryCode?.takeIf { it.isNotBlank() }?.let { parameter("countrycode", it) }
            parameter("limit", RAW_LIMIT)
            parameter("hidebroken", true)
            parameter("order", "clickcount")
            parameter("reverse", true)
        }.body<List<Station>>().clean()
    }

    /** Las más escuchadas de un país: es lo que se enseña antes de que el usuario escriba nada. */
    suspend fun topIn(countryCode: String): List<Station> =
        httpClient.get("/json/stations/bycountrycodeexact/$countryCode") {
            parameter("limit", RAW_LIMIT)
            parameter("hidebroken", true)
            parameter("order", "clickcount")
            parameter("reverse", true)
        }.body<List<Station>>().clean()

    /**
     * Vuelve a pedir al directorio UNA emisora por su uuid, para saber su URL de hoy.
     *
     * Las emisoras se mudan de servidor y las URLs guardadas caducan: la Cadena SER del usuario apuntaba a
     * `21493.live.streamtheworld.com`, un nodo que ya ni resuelve en DNS, mientras el directorio daba otra
     * dirección que funcionaba. Sin esto, una emisora perfectamente viva se queda muerta en la lista para
     * siempre y no hay forma de saber por qué.
     *
     * `null` si el directorio ya no la tiene (responde `[]`, comprobado) o si falla la petición: en ambos
     * casos lo que hay guardado se deja en paz.
     */
    suspend fun byUuid(uuid: String): Station? {
        if (uuid.isBlank()) return null
        return runCatching {
            httpClient.get("/json/stations/byuuid/$uuid").body<List<Station>>()
        }.getOrNull()?.firstOrNull()?.takeIf { it.url.isNotBlank() }
    }

    /**
     * Avisa al directorio de que se ha puesto una emisora.
     *
     * Lo pide su política y es lo que alimenta el `clickcount` con el que se ordenan las búsquedas: si nadie
     * lo manda, el ranking se degrada para todos. Falla en silencio: no vamos a estropearle la reproducción
     * a nadie porque una estadística no salga.
     */
    suspend fun reportPlay(uuid: String) {
        if (uuid.isBlank()) return
        runCatching { httpClient.get("/json/url/$uuid") }
    }

    /**
     * Quita del resultado lo que no sirve.
     *
     * **El directorio tiene spam**, y no es anecdótico: pidiendo el tag `reggaeton` en España, 4 de 6
     * resultados eran la misma red (rautemusik/breakz) con nombres de 300 caracteres llenos de palabras
     * clave para colarse en todas las búsquedas. Sin esto, una lista de emisoras se llena de basura.
     */
    internal fun List<Station>.clean(): List<Station> {
        val perHost = mutableMapOf<String, Int>()
        return asSequence()
            .filter { it.url.isNotBlank() && it.name.isNotBlank() }
            .filterNot { looksLikeSpam(it.name) }
            // Antes del tope: si no, una emisora repetida gastaba el hueco de otra distinta del mismo host.
            .distinctBy { it.url.trimEnd('/').lowercase() }
            .filter { station ->
                // Tope por host: una misma red no puede acaparar la lista aunque cada entrada parezca legítima.
                val host = station.url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
                if (sharedHosts.any { host == it || host.endsWith(".$it") }) return@filter true
                val count = perHost.getOrDefault(host, 0)
                perHost[host] = count + 1
                count < MAX_PER_HOST
            }
            .toList()
    }

    /** Un nombre larguísimo o cargado de separadores es una lista de palabras clave, no un nombre. */
    private fun looksLikeSpam(name: String): Boolean =
        name.length > MAX_SENSIBLE_NAME || name.count { it == ',' || it == '|' } >= 5
}
