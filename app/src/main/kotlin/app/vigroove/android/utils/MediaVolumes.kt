package app.vigroove.android.utils

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.getSystemService

private const val PRIMARY_VOLUME = "primary"

/** Volúmenes de almacenamiento (memoria interna, tarjeta SD, USB) que se pueden leer ahora mismo. */
val Context.mountedVolumes: Set<String>
    get() = getSystemService<StorageManager>()
        ?.storageVolumes
        .orEmpty()
        .filter {
            it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY
        }
        .mapTo(mutableSetOf()) { it.uuid ?: PRIMARY_VOLUME }

/**
 * Los ids de [candidates] que ya no existen en el teléfono.
 *
 * MediaStore no dice en qué volumen estaba lo que ya no devuelve. Así que si falta alguno de los volúmenes
 * vistos antes ([known]), un tema ausente puede estar en la tarjeta que se ha sacado, y no se borra nada. Lo
 * mismo con [found] vacío: pasa con el permiso recién revocado o el almacenamiento aún montándose.
 */
internal fun staleLocalSongs(
    candidates: List<String>,
    found: Set<String>,
    known: Set<String>,
    mounted: Set<String>
) = if (found.isEmpty() || !mounted.containsAll(known)) emptyList() else candidates.filterNot { it in found }
