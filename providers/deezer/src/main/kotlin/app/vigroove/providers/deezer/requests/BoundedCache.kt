package app.vigroove.providers.deezer.requests

import java.util.Collections

/**
 * Caché LRU acotada y thread-safe para los resultados de Deezer (portada, álbum, artista, género).
 *
 * Antes eran `ConcurrentHashMap` sin tope: crecían sin límite durante toda la vida del proceso —incluidos los
 * negativos `""`—, un leak lento pero monótono en sesiones largas y, sobre todo, en el servicio de Android.
 * Con esto se expulsa la entrada menos usada al pasar de [maxSize] (LinkedHashMap en modo acceso).
 */
internal fun <K, V> lruCache(maxSize: Int): MutableMap<K, V> =
    Collections.synchronizedMap(object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = size > maxSize
    })
