package app.vigroove.android.models

import androidx.room.Embedded

/**
 * Resultados agregados de la tabla `Event` para la pantalla de resumen de escucha (el "Wrapped/Recap",
 * pendiente de nombre propio). Cada fila junta la entidad (canción/artista/álbum) con cuántas veces se
 * reprodujo en el periodo (`playCount`) y cuánto tiempo sumó (`playTimeMs`).
 */
data class StatSong(
    @Embedded val song: Song,
    val playCount: Int,
    val playTimeMs: Long
)

data class StatArtist(
    @Embedded val artist: Artist,
    val playCount: Int,
    val playTimeMs: Long
)

data class StatAlbum(
    @Embedded val album: Album,
    val playCount: Int,
    val playTimeMs: Long
)

/** Tiempo escuchado por mes (1-12). Se agrupa luego en estaciones para la tendencia por temporada. */
data class MonthStat(
    val month: Int,
    val playTimeMs: Long
)

/** Tiempo y reproducciones por dispositivo (Android · modelo, "Android Auto"…), para el % de uso por sitio. */
data class DeviceStat(
    val device: String,
    val playTimeMs: Long,
    val playCount: Int
)

/** Tiempo escuchado por hora del día (0-23). Se pliega en franjas (madrugada/mañana/tarde/noche) en la UI. */
data class HourStat(
    val hour: Int,
    val playTimeMs: Long
)
