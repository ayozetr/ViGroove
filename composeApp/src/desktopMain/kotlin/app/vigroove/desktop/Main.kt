package app.vigroove.desktop

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.vigroove.ViGrooveTheme
import app.vigroove.android.LocalPlayerAwareWindowInsets
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.MenuState
import app.vigroove.core.ui.ColorSource
import app.vigroove.core.ui.rippleConfiguration
import app.vigroove.core.ui.shimmerTheme
import app.vigroove.desktop.data.AppearancePreferences
import app.vigroove.desktop.data.UI_SCALE_RANGE
import app.vigroove.nav.AppRoot
import app.vigroove.nav.LocalNavigator
import app.vigroove.nav.Navigator
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.VlcjPlayerController
import app.vigroove.player.toSong
import com.valentinilk.shimmer.LocalShimmerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage

/** Descarga y decodifica una imagen (carátula) en un [ImageBitmap] para la extracción de color dinámico. */
private suspend fun loadCoverBitmap(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        // Con timeouts: `openStream()` a secas no los tiene y la cancelación de la corrutina NO interrumpe el
        // socket bloqueado; saltar temas rápido acumulaba hilos de IO colgados. readTimeout los libera.
        val conn = java.net.URI(url).toURL().openConnection().apply {
            connectTimeout = 8000
            readTimeout = 8000
        }
        val bytes = conn.getInputStream().use { it.readBytes() }
        org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
    }.getOrNull()
}

fun main() {
    // Una sola instancia. Si ya hay otra, se le pide que se asome y este proceso se va: pulsar el lanzador
    // con la app abierta tiene que traer SU ventana, no arrancar un segundo reproductor sobre la misma BD.
    if (!SingleInstance.acquire()) {
        if (!SingleInstance.raiseRunning()) app.vigroove.player.raiseRunningInstance()
        return
    }
    ui()
}

@OptIn(ExperimentalMaterial3Api::class)
private fun ui() = application {
    // Configura el disk cache de Coil (portadas) en ruta conocida, para poder medirlo/borrarlo desde Ajustes.
    remember { app.vigroove.desktop.data.CacheManager.configureImageLoader() }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    // Icono de la ventana: sin esto el gestor de ventanas muestra el logo por defecto de Java/Compose en la
    // barra de título y el panel. Se carga `vigroove.png` (el mismo del empaquetado) del classpath; si algo
    // fallara, se queda a null y no rompe el arranque.
    val appIcon = remember {
        runCatching {
            Thread.currentThread().contextClassLoader
                ?.getResourceAsStream("vigroove.png")
                ?.use { BitmapPainter(SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }
        }.getOrNull()
    }

    // Construir el reproductor es lo ÚNICO que puede tumbar la app antes de pintar nada: si falta libVLC,
    // `AudioPlayerComponent()` lanza `UnsatisfiedLinkError` dentro del `init` y el proceso muere **sin
    // ventana ni mensaje** — el usuario hace doble clic y no pasa absolutamente nada.
    //
    // Con esto al menos se abre una ventana que dice qué falta. Importa sobre todo en **Windows**, donde no
    // hay `AppRun` que prepare el entorno y el `.exe` depende de que `packaging/windows/bundle.ps1` haya
    // metido `libvlc.dll` en su sitio.
    val controller = remember { runCatching { VlcjPlayerController(scope) }.getOrNull() }
    if (controller == null) {
        FatalErrorWindow(::exitApplication)
        return@application
    }

    val navigator = remember { Navigator() }
    val menuState = remember { MenuState() }

    // Traer la ventana delante: lo piden el panel (MPRIS) y una segunda instancia, desde sus propios hilos.
    val windowState = rememberWindowState()
    var frame by remember { mutableStateOf<java.awt.Window?>(null) }
    val raise = remember {
        {
            java.awt.EventQueue.invokeLater {
                windowState.isMinimized = false
                frame?.toFront()
                frame?.requestFocus()
            }
        }
    }
    remember { SingleInstance.listen(raise) }

    // Apagado por SIGTERM: cerrar sesión, apagar el equipo o un `kill` a secas.
    //
    // `onCloseRequest` (la X) sí limpiaba, pero **no se ejecuta en ninguno de esos casos**, y `release()` es
    // justo quien vuelca las estadísticas de escucha y guarda la cola. O sea que apagar el ordenador con
    // ViGroove abierta perdía en qué punto de qué canción ibas. El hook de la JVM sí corre con SIGTERM.
    //
    // Se solapa a propósito con la X y con el `exitProcess` de restaurar un backup: la limpieza tiene que
    // pasar por los tres caminos, y llamarla de más es gratis. `release()` lleva su propio candado
    // (`AtomicBoolean`) justo para esto — comprobado que sin él `component.release()` de vlcj se ejecutaría
    // dos veces sobre el mismo objeto nativo.
    remember {
        Runtime.getRuntime().addShutdownHook(
            Thread {
                app.vigroove.player.MprisService.stop()
                app.vigroove.player.YtDlpServer.stop()
                runCatching { controller.release() }
                runCatching { app.vigroove.desktop.data.RadioLibrary.flush() }
            }
        )
    }

    // En segundo plano, para que la primera canción no tenga que esperarlo.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { app.vigroove.player.YtDlpServer.prepare() } }
    }

    // MPRIS: teclas multimedia + control desde el panel (Linux). No-op si no hay bus de sesión.
    androidx.compose.runtime.DisposableEffect(Unit) {
        app.vigroove.player.MprisService.start(
            controller = controller,
            scope = scope,
            onRaise = raise,
            onQuit = { controller.release(); exitApplication() }
        )
        onDispose { app.vigroove.player.MprisService.stop() }
    }

    // Discord Rich Presence (nativo). Se (re)inicia al cambiar el toggle en Ajustes. Client ID fijo en DiscordRpc.
    androidx.compose.runtime.DisposableEffect(app.vigroove.desktop.data.DiscordPreferences.enabled) {
        if (app.vigroove.desktop.data.DiscordPreferences.enabled) {
            app.vigroove.player.DiscordRpc.start(controller, scope)
        }
        onDispose { app.vigroove.player.DiscordRpc.stop() }
    }

    Window(
        onCloseRequest = { app.vigroove.player.MprisService.stop(); controller.release(); exitApplication() },
        title = "ViGroove",
        icon = appIcon,
        state = windowState,
        // Espacio = play/pausa global. Va en `onPreviewKeyEvent` (fase descendente) para adelantarse al
        // botón "siguiente" enfocado, que si no captura el Espacio como click. PERO se salta cuando hay un
        // campo de texto enfocado (diálogo de nueva playlist, editar letra, importar, búsqueda…): si no, el
        // espacio no se escribía y togglaba la reproducción ("my mix" → "mymix"). El caso Search se mantiene
        // como red de seguridad por si el rastreo de foco fallara.
        // Atajos de teclado (ver [KeyboardShortcuts]). Van en `onPreviewKeyEvent` (fase descendente) para
        // adelantarse al control que tenga el foco: si no, el botón "siguiente" enfocado se come el Espacio
        // como si fuera un clic. La guarda de campo de texto vive dentro del propio manejador.
        onPreviewKeyEvent = { event ->
            KeyboardShortcuts.handle(
                event = event,
                controller = controller,
                onSearch = { navigator.push(app.vigroove.nav.Destination.Search()) },
                onToggleLike = {
                    controller.currentItem.value?.let { item ->
                        app.vigroove.desktop.data.Database.toggleLike(item.toSong())
                    }
                },
                onQuit = { controller.release(); exitApplication() }
            )
        },
        onKeyEvent = { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                when {
                    menuState.isDisplayed -> {
                        menuState.hide()
                        true
                    }

                    navigator.playerExpanded -> {
                        navigator.playerExpanded = false
                        true
                    }

                    navigator.canPop -> {
                        navigator.pop()
                        true
                    }

                    else -> false
                }
            } else false
        }
    ) {
        androidx.compose.runtime.DisposableEffect(window) {
            frame = window
            // Más pequeña ya no cabrían ni los controles del reproductor.
            window.minimumSize = java.awt.Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT)
            onDispose { frame = null }
        }

        // Color dinámico: carga la carátula del tema en reproducción y la pasa al tema para derivar
        // el acento (y el fondo del reproductor) de sus colores, como en ViTune móvil.
        val currentItem by controller.currentItem.collectAsState()
        var coverBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(currentItem?.id, AppearancePreferences.colorSource) {
            coverBitmap = if (AppearancePreferences.colorSource == ColorSource.Dynamic) {
                currentItem?.artworkUrl?.let { loadCoverBitmap(it) }
            } else null
        }

        ViGrooveTheme(
            source = AppearancePreferences.colorSource,
            mode = AppearancePreferences.colorMode,
            darkness = AppearancePreferences.darkness,
            fontFamily = AppearancePreferences.fontFamily,
            applyFontPadding = AppearancePreferences.applyFontPadding,
            thumbnailRoundness = AppearancePreferences.thumbnailRoundness.dp,
            image = coverBitmap
        ) {
            CompositionLocalProvider(
                // Escala de la interfaz. Se cambia la DENSIDAD y no el tamaño de fuente: así crece todo a
                // la vez —iconos, márgenes, carátulas y texto— y la pantalla sigue siendo la misma, en vez
                // de quedarse con letras grandes dentro de controles pequeños.
                //
                // `fontScale` se deja como está para no pisar la accesibilidad del sistema.
                LocalDensity provides with(LocalDensity.current) {
                    Density(
                        density = density * AppearancePreferences.uiScale.coerceIn(UI_SCALE_RANGE),
                        fontScale = fontScale
                    )
                },
                LocalMenuState provides menuState,
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalPlayerController provides controller,
                LocalNavigator provides navigator,
                // Ripple y shimmer con el tema de ViGroove (paleta y alfas propias, no los de Material por
                // defecto). Van aquí porque `ViGrooveTheme` ya ha provisto `LocalAppearance` del que ambos
                // derivan. Es lo que hace el `MainApplication` de Android.
                LocalIndication provides ripple(),
                LocalRippleConfiguration provides rippleConfiguration(),
                LocalShimmerTheme provides shimmerTheme()
            ) {
                AppRoot(navigator = navigator)
            }
        }
    }
}

private const val MIN_WINDOW_WIDTH = 360
private const val MIN_WINDOW_HEIGHT = 480

/**
 * Ventana mínima para el único fallo que impide arrancar: no se pudo inicializar el audio (falta libVLC).
 *
 * Deliberadamente **sin el tema de la app ni componentes propios**: si el reproductor no se pudo construir,
 * cuanto menos dependa esta pantalla, más probable es que llegue a verse. Es la diferencia entre "la app no
 * abre" y "la app me dice qué le falta".
 */
@Composable
private fun ApplicationScope.FatalErrorWindow(onClose: () -> Unit) = Window(
    onCloseRequest = onClose,
    title = "ViGroove",
    state = rememberWindowState(width = 520.dp, height = 260.dp)
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF141419)).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicText(
            text = "ViGroove couldn't start",
            style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        )
        BasicText(
            text = "Audio could not be initialised because libVLC is missing.\n\n" +
                "If you are running the AppImage or the Windows installer this shouldn't happen — " +
                "please report it. If you are running from source, install VLC and try again.",
            style = TextStyle(color = Color(0xFFB0B0B8), fontSize = 13.sp)
        )
    }
}
