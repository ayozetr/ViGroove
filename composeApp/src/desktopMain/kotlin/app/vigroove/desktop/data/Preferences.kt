package app.vigroove.desktop.data

import app.vigroove.compose.preferences.FilePreferencesStorage
import app.vigroove.compose.preferences.PreferencesHolder
import app.vigroove.core.ui.BuiltInFontFamily
import app.vigroove.core.ui.ColorMode
import app.vigroove.core.ui.ColorSource
import app.vigroove.core.ui.Darkness
import app.vigroove.core.ui.ThumbnailRoundness

/**
 * Preferencias de apariencia (persistidas en `~/.config/ViGroove/appearance.properties`).
 * Los valores son estado reactivo de Compose: al cambiarlos, el tema se recompone.
 * Los defaults COINCIDEN con los que usaba `ViGrooveTheme` para que por defecto se vea idéntico.
 */
object AppearancePreferences : PreferencesHolder(FilePreferencesStorage("appearance")) {
    var colorSource by enum(ColorSource.Dynamic)
    var colorMode by enum(ColorMode.System)
    var darkness by enum(Darkness.Normal)
    var fontFamily by enum(BuiltInFontFamily.Poppins)
    var thumbnailRoundness by enum(ThumbnailRoundness.Medium)
    var applyFontPadding by boolean(false)
    var hideExplicit by boolean(false) // oculta los temas explícitos en toda la app (y el player los salta)

    /**
     * Escala de toda la interfaz, 1f = tamaño nativo.
     *
     * Hace falta porque **el escritorio no hereda el escalado del sistema**: en un panel 4K de 31" con
     * Plasma al 115%, la ventana se dibuja al 100% y todo sale minúsculo. Java decide su escala con
     * `sun.java2d.uiScale` / `GDK_SCALE`, y bajo Wayland esas variables no las pone nadie, así que se queda
     * en 1 pase lo que pase en los ajustes del escritorio.
     *
     * Se deja como número y no como "automático": el tamaño físico de la pantalla no llega a la aplicación
     * de forma fiable, y adivinarlo mal es peor que dejar que se elija. Ver [UI_SCALE_RANGE].
     */
    var uiScale by float(1f)
}

/** Límites de [AppearancePreferences.uiScale]. Por debajo no se lee y por encima no cabe nada. */
val UI_SCALE_RANGE = 0.75f..2f

/** Preferencias del reproductor (persistidas en `~/.config/ViGroove/player.properties`). */
object PlayerPreferences : PreferencesHolder(FilePreferencesStorage("player")) {
    var wavySeekBar by boolean(true)                 // onda animada en la barra de progreso
    var skipOnError by boolean(false)                // saltar al siguiente si un tema falla al cargar
    var showPreviousButtonInMiniPlayer by boolean(true) // botón "anterior" en el mini-player
    var volume by int(100)                           // volumen de reproducción (0..100), aplicado a libVLC
    var normalizeVolume by boolean(false)            // normalizador dinámico de libVLC (temas al mismo nivel)
    var sponsorBlock by boolean(true)                // saltar tramos "music_offtopic" (intros/outros no musicales)

    /**
     * Disposición de los controles del reproductor. Los DOS son del original (trae ambos y su selector).
     *
     * **Default: [PlayerLayout.Classic]** — el original arranca en [PlayerLayout.New]; es una divergencia
     * DELIBERADA, decidida con el usuario (2026-07-15), no un despiste.
     */
    var playerLayout by enum(PlayerLayout.Classic)
    var showLike by boolean(true)                    // corazón en la fila del seek (solo layout Moderno)
    var speed by float(1f)                           // velocidad de reproducción (libVLC conserva el tono)

    /**
     * Segundos de fundido entre temas (0 = desactivado, que es el valor por defecto).
     *
     * Es un **fundido**, no un crossfade solapado: baja el volumen al final del tema y lo sube al empezar el
     * siguiente. Solapar de verdad el audio de dos pistas exige DOS reproductores de libVLC sonando a la
     * vez, y aquí hay uno solo; montarlo sería rehacer el controlador entero. Esto quita el corte seco entre
     * temas, que es lo que se nota.
     */
    var fadeSeconds by float(0f)
    var isShowingSynchronizedLyrics by boolean(true) // letra sincronizada (vs. plana), si el tema tiene ambas

    /**
     * Modo de repetición, **persistido**. Antes vivía solo en memoria (`MutableStateFlow(RepeatMode.OFF)`),
     * así que lo ponías en bucle, cerrabas la app y al abrir volvía a OFF sin más. El original sí lo guarda
     * (`trackLoopEnabled` / `queueLoopEnabled`), solo que como dos booleanos en vez de un enum.
     *
     * Se guarda el nombre del enum de `player/PlayerController.kt`; a `RepeatMode` no se le puede referenciar
     * desde aquí sin acoplar `data` a `player`, así que el controlador traduce en ambos sentidos.
     */
    var repeatMode by string("OFF")

    enum class PlayerLayout { Classic, New }
}

/**
 * Ecualizador (persistido en `~/.config/ViGroove/equalizer.properties`). Las ganancias por banda se
 * guardan como CSV en [bands] (una por banda de libVLC). Es funcionalidad propia de escritorio.
 */
object EqualizerPreferences : PreferencesHolder(FilePreferencesStorage("equalizer")) {
    var enabled by boolean(false)
    var preamp by float(12f)   // preamp por defecto de libVLC (dB)
    var bands by string("")    // ganancias por banda en dB, separadas por comas
    var selectedPreset by string("")  // último preset aplicado ("" = ajuste manual/personalizado)
}

/** Estado de UI persistido (pestaña activa de la Home, etc.). */
object UIStatePreferences : PreferencesHolder(FilePreferencesStorage("ui")) {
    var homeScreenTabIndex by int(1) // Discover por defecto (con contenido en un primer arranque)
    // Pestaña activa de los resultados de búsqueda: persistida para que no se resetee a "Songs" al reentrar.
    var searchResultsTabIndex by int(0)
}

/** Biblioteca local: carpeta de música elegida (para la pestaña "Local"). */
object LibraryPreferences : PreferencesHolder(FilePreferencesStorage("library")) {
    var localMusicFolder by string("")
    // Buscar portada online SOLO para los ficheros locales que no traen ninguna. La carátula incrustada
    // en el fichero SIEMPRE manda sobre esto (nunca se pisa por una de internet).
    var fetchLocalCovers by boolean(true)
}

/** Emisoras de radio. La lista vive en `radios.tsv`; aquí solo van sus ajustes. */
object RadioPreferences : PreferencesHolder(FilePreferencesStorage("radio")) {
    /**
     * Buscar la carátula del tema que suena en directo.
     *
     * Apagable porque implica contarle a Deezer lo que estás escuchando en cada cambio de canción — el
     * mismo compromiso que `fetchLocalCovers`, y por eso se decide igual: a la vista y en manos del
     * usuario. Con esto apagado se sigue viendo el TÍTULO (eso sale del propio stream, no de terceros);
     * lo único que se pierde es la portada.
     */
    var fetchLiveCovers by boolean(true)

    /**
     * Emisoras en rejilla (con portada) o en lista.
     *
     * Empieza en LISTA, al revés que otras pantallas: una emisora sin `favicon` en el directorio solo tiene
     * el cuadro con su inicial, y una rejilla de iniciales dice bastante menos que una lista de nombres.
     */
    var asGrid by boolean(false)
}

/** Discord Rich Presence (persistido en `~/.config/ViGroove/discord.properties`). El Client ID es fijo (en `DiscordRpc`). */
/**
 * Control sobre los datos que la app registra de ti. Los tres "pause" existen en el original
 * (`DataPreferences`) y aquí faltaban por completo: se escribía historial, tiempo escuchado e historial
 * de búsqueda **sin forma de pararlo**.
 */
object DataPreferences : PreferencesHolder(FilePreferencesStorage("data")) {
    var pauseHistory by boolean(false)        // no registrar qué temas suenan (alimenta "Historial")
    var pausePlaytime by boolean(false)       // no sumar tiempo escuchado (alimenta "Mi top")
    var pauseSearchHistory by boolean(false)  // no guardar lo que buscas
    var topListLength by int(100)             // cuántos temas tiene "Mi top N" (el original: configurable)
}

object DiscordPreferences : PreferencesHolder(FilePreferencesStorage("discord")) {
    var enabled by boolean(false)
}
