package app.vigroove.player

import java.util.Collections

/**
 * Caché LRU acotada y thread-safe para las respuestas de red que el reproductor memoriza.
 *
 * Las tres cachés del escritorio (portadas de Deezer, tramos de SponsorBlock y las imágenes subidas a
 * Discord) eran `ConcurrentHashMap` sin tope: crecían durante toda la vida del proceso —incluidas las
 * entradas negativas, que son las más frecuentes— y ViGroove es una app que se deja abierta días. No es
 * una fuga rápida, pero sí monótona: nada las vaciaba nunca.
 *
 * Con esto se expulsa la entrada menos usada al pasar de [maxSize] (`LinkedHashMap` en modo acceso).
 * Es el mismo enfoque que ya usa `providers/deezer`; aquí hace falta una copia propia porque aquella es
 * `internal` de su módulo.
 */
fun <K, V> lruCache(maxSize: Int): MutableMap<K, V> =
    Collections.synchronizedMap(object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = size > maxSize
    })
