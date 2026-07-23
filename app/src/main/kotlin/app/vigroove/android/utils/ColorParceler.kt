package app.vigroove.android.utils

import android.os.Parcel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.parcelize.Parceler

/**
 * Serializa un [Color] de Compose dentro de un `@Parcelize` (lo usa `models/Mood`).
 *
 * Vivía en `core:ui`, pero el port de ese módulo a Kotlin Multiplatform lo dejó fuera: `Parceler`
 * es de `kotlin-parcelize`, que es **Android-only**, y `core:ui` es común. Como el único
 * consumidor es `:app` (que ya aplica el plugin parcelize), vive aquí en vez de reintroducir
 * parcelize en `core:ui`.
 */
object ColorParceler : Parceler<Color> {
    override fun create(parcel: Parcel): Color = Color(parcel.readInt())
    override fun Color.write(parcel: Parcel, flags: Int) = parcel.writeInt(toArgb())
}
