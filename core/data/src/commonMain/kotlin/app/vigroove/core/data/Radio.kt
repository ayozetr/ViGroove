package app.vigroove.core.data

// Modelo y reglas de las emisoras de radio, comunes a escritorio y Android.
//
// Vive en `core:data` y no en la app de escritorio porque las dos plataformas necesitan exactamente lo
// mismo: qué es una emisora, cómo se reconoce su id y cómo se leen las listas que pega el usuario. Lo único
// que cambia por plataforma es dónde se guarda el fichero y quién reproduce el stream.

/** Prefijo del id de una emisora. Igual que `local:`, dice de qué va lo que suena. */
const val RADIO_KEY_PREFIX = "radio:"

/** ¿Este id es el de una emisora de radio? */
fun String.isRadio() = startsWith(RADIO_KEY_PREFIX)

/**
 * Una emisora que el usuario ha añadido.
 *
 * [imageUrl] es la portada que él haya elegido y manda sobre cualquier otra: si la ha puesto a mano, es la
 * que quiere ver.
 */
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val imageUrl: String? = null,
    val tags: String? = null,
    val country: String? = null,
    val addedAt: Long = 0L,
    /**
     * Identificador en el directorio del que vino, si vino de uno.
     *
     * Hace falta para avisarle de que la emisora se ha reproducido: es lo que alimenta su ranking, y lo que
     * su política pide a cambio de dejar usar la API sin clave. `null` = la añadió el usuario a mano.
     */
    val directoryId: String? = null,
    /** Marcada por el usuario. Las favoritas se listan primero: es su forma de ordenar la lista. */
    val favorite: Boolean = false
) {
    /** El id que ve el reproductor: `radio:<url>`, para poder sacar la URL sin consultar nada. */
    val playableId get() = "$RADIO_KEY_PREFIX$streamUrl"
}

/**
 * Lee una lista pegada por el usuario y saca emisoras de ella.
 *
 * **Tolerante a propósito.** Una línea puede ser una URL pelada o traer más campos separados por `|`; se
 * cogen la URL y, si viene, el nombre, y **el resto se ignora sin protestar**. Así se puede pegar lo que
 * uno tenga por ahí sin limpiarlo antes, que es de lo que va esto: el usuario ya tiene sus emisoras en
 * algún sitio y solo quiere traerlas.
 *
 * [idFactory] lo pone quien llama porque generar identificadores no es igual en todas partes.
 * [hostOf] da el nombre provisional cuando no se indica ninguno.
 */
fun parseStationLines(
    text: String,
    idFactory: () -> String,
    hostOf: (String) -> String
): List<RadioStation> = text.lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") }
    .mapNotNull { line ->
        val parts = line.split('|').map { it.trim() }
        val url = parts.firstOrNull()?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: return@mapNotNull null
        RadioStation(
            id = idFactory(),
            name = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: hostOf(url),
            streamUrl = url,
            tags = parts.getOrNull(2)?.takeIf { it.isNotEmpty() },
            country = parts.getOrNull(3)?.takeIf { it.isNotEmpty() }
        )
    }
    .toList()

/**
 * `icy-name` genéricos que valen menos que el host de la URL: los pone el software de streaming por
 * defecto y el operador nunca los cambia. Comprobado en vivo con Rumberos FM ("My Station name").
 */
private val GENERIC_STATION_NAMES = setOf(
    "my station name",
    "no name",
    "unnamed station",
    "unspecified name",
    "shoutcast server",
    "icecast server",
    "stream",
    "default"
)

/** ¿Sirve de algo este `icy-name`, o es el que trae el servidor de fábrica? */
fun isUsefulStationName(name: String?): Boolean =
    !name.isNullOrBlank() && name.trim().lowercase() !in GENERIC_STATION_NAMES

/** `StreamTitle='Artista - Título';` -> `Artista - Título`. */
fun parseStreamTitle(raw: String): String? =
    Regex("StreamTitle='(.*?)';").find(raw.trimEnd(' '))
        ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Emisora venida de un directorio online.
 *
 * [directoryId] guarda el identificador de origen: hace falta para avisar al directorio de que la emisora
 * se ha reproducido, que es lo que alimenta su ranking (y lo que su política pide a cambio de usarla).
 */
fun radioStationFromDirectory(
    id: String,
    directoryId: String,
    name: String,
    streamUrl: String,
    imageUrl: String?,
    tags: String?,
    country: String?,
    now: Long
) = RadioStation(
    directoryId = directoryId.takeIf { it.isNotBlank() },
    id = id,
    name = name.trim(),
    streamUrl = streamUrl.trim(),
    imageUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() },
    // Los tags del directorio vienen como "pop,rock,80s": se deja el primero, que es el que orienta, en vez
    // de una ristra que no cabe en una fila.
    tags = tags?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
    country = country?.trim()?.takeIf { it.isNotEmpty() },
    addedAt = now
)

/**
 * Orden en el que se enseñan las emisoras: **las favoritas primero**.
 *
 * Dentro de cada grupo se respeta el orden que ya tenían (el de alta), porque `sortedByDescending` es
 * estable: marcar una favorita sube esa y no baraja el resto de la lista. Es el mismo orden en el móvil, el
 * escritorio y el coche, que es lo que permite buscar una emisora a ciegas mientras conduces.
 */
fun List<RadioStation>.sortedForDisplay(): List<RadioStation> = sortedByDescending { it.favorite }

/** Serializa una emisora a una línea TSV. Los separadores se limpian para no romper el formato. */
fun RadioStation.toTsvLine(): String = listOf(
    id,
    name,
    streamUrl,
    imageUrl.orEmpty(),
    tags.orEmpty(),
    country.orEmpty(),
    addedAt.toString(),
    directoryId.orEmpty(),
    if (favorite) "1" else ""
).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ') }

/** Lee una línea TSV. `null` si le falta lo imprescindible: se descarta esa, no el fichero entero. */
fun radioStationFromTsv(line: String, hostOf: (String) -> String): RadioStation? {
    if (line.isBlank()) return null
    val p = line.split('\t')
    val id = p.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return null
    val url = p.getOrNull(2)?.takeIf { it.isNotEmpty() } ?: return null
    return RadioStation(
        id = id,
        name = p.getOrNull(1).orEmpty().ifEmpty { hostOf(url) },
        streamUrl = url,
        imageUrl = p.getOrNull(3).orEmpty().ifEmpty { null },
        tags = p.getOrNull(4).orEmpty().ifEmpty { null },
        country = p.getOrNull(5).orEmpty().ifEmpty { null },
        addedAt = p.getOrNull(6)?.toLongOrNull() ?: 0L,
        // Columna añadida después: los `radios.tsv` escritos antes no la traen y se leen igual.
        directoryId = p.getOrNull(7).orEmpty().ifEmpty { null },
        favorite = p.getOrNull(8) == "1"
    )
}
