package app.vigroove.android.models

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

@Immutable
@Entity(
    primaryKeys = ["songId", "playlistId"],
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SongPlaylistMap(
    @ColumnInfo(index = true) val songId: String,
    @ColumnInfo(index = true) val playlistId: Long,
    val position: Int
)

/**
 * Las filas que cambian al llevar la canción del índice [from] al [to], ya con su posición nueva.
 *
 * La lista viene ordenada por posición. De paso se renumera entera (0, 1, 2…), así que los huecos que hubiera
 * —de repetidos ignorados o canciones borradas— desaparecen.
 */
internal fun List<SongPlaylistMap>.moved(from: Int, to: Int): List<SongPlaylistMap> {
    if (from !in indices) return emptyList()

    val current = toSet()
    return toMutableList()
        .apply { add(to.coerceIn(indices), removeAt(from)) }
        .mapIndexed { index, map -> map.copy(position = index) }
        .filterNot { it in current }
}
