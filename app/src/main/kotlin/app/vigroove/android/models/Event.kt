package app.vigroove.android.models

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Immutable
@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(index = true) val songId: String,
    val timestamp: Long,
    val playTime: Long,
    // Dónde se reprodujo (para el Grooveback: % de uso por dispositivo, y tiempo en el coche). Nullable con
    // default null → la auto-migración a v31 la añade sola; los eventos viejos quedan con `device = null`.
    val device: String? = null
)
