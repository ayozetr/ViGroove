package app.vigroove.android.utils

/**
 * La primera letra que encuentre alguna de las [sources], por orden.
 *
 * Distingue "no hay letra" de "no se ha podido saber": devuelve una cadena vacía si TODAS contestaron sin
 * letra, y null si no apareció pero alguna falló. Solo lo primero se puede guardar como respuesta definitiva.
 */
internal suspend fun firstLyrics(vararg sources: suspend () -> Result<String?>?): String? {
    var failed = false

    sources.forEach { source ->
        val result = source()
        if (result == null || result.isFailure) failed = true
        result?.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
    }

    return if (failed) null else ""
}
