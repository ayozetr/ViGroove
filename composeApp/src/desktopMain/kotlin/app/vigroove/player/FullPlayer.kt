package app.vigroove.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.onClick
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.DownloadButton
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.PlaybackSpeedDialog
import app.vigroove.android.ui.components.themed.SleepTimerDialog
import app.vigroove.android.utils.align
import app.vigroove.android.utils.bold
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_down
import app.vigroove.composeapp.generated.resources.ellipsis_horizontal
import app.vigroove.composeapp.generated.resources.expand
import app.vigroove.composeapp.generated.resources.explicit
import app.vigroove.composeapp.generated.resources.heart
import app.vigroove.composeapp.generated.resources.heart_outline
import app.vigroove.composeapp.generated.resources.live
import app.vigroove.composeapp.generated.resources.pause
import app.vigroove.composeapp.generated.resources.play
import app.vigroove.composeapp.generated.resources.play_skip_back
import app.vigroove.composeapp.generated.resources.play_skip_forward
import app.vigroove.composeapp.generated.resources.playlist
import app.vigroove.composeapp.generated.resources.repeat
import app.vigroove.composeapp.generated.resources.repeat_on
import app.vigroove.composeapp.generated.resources.text
import app.vigroove.composeapp.generated.resources.volume_off
import app.vigroove.composeapp.generated.resources.volume_up
import app.vigroove.core.data.isRadio
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.favoritesIcon
import app.vigroove.core.ui.overlay
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.Database
import app.vigroove.nav.Destination
import app.vigroove.nav.LocalNavigator
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private fun formatMs(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

/**
 * Control de volumen del reproductor: icono de altavoz (muta con **clic**, ajusta con la **rueda**) que,
 * al **pasar el ratón por encima**, despliega una **barra vertical** justo debajo para ajuste preciso.
 */
@Composable
private fun VolumeControl() {
    val (colorPalette) = LocalAppearance.current
    val volume by AudioEffects.volume.collectAsState()
    var iconHovered by remember { mutableStateOf(false) }
    var sliderHovered by remember { mutableStateOf(false) }
    val showSlider = iconHovered || sliderHovered

    // Un pointerInput reutilizable: actualiza el flag de hover y ajusta el volumen con la rueda.
    fun Modifier.volumeHover(setHover: (Boolean) -> Unit): Modifier = this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                when (event.type) {
                    PointerEventType.Enter -> setHover(true)
                    PointerEventType.Exit -> setHover(false)
                    PointerEventType.Scroll -> {
                        val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (dy != 0f) AudioEffects.setVolume(AudioEffects.volume.value + if (dy < 0f) 5 else -5)
                    }
                    else -> {}
                }
            }
        }
    }

    Box {
        Box(
            modifier = Modifier.size(40.dp).clip(20.dp.roundedShape)
                .volumeHover { iconHovered = it }
                .clickable { AudioEffects.toggleMute() },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(if (volume == 0) Res.drawable.volume_off else Res.drawable.volume_up),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (volume == 0) colorPalette.textDisabled else colorPalette.textSecondary),
                modifier = Modifier.size(22.dp)
            )
        }

        if (showSlider) Popup(
            // 38dp: el popup se solapa ~2dp con el icono para que el hover no se corte al pasar de uno a otro.
            alignment = Alignment.TopCenter,
            offset = IntOffset(0, with(LocalDensity.current) { 38.dp.roundToPx() })
        ) {
            Box(
                modifier = Modifier
                    .volumeHover { sliderHovered = it }
                    .clip(12.dp.roundedShape)
                    .background(colorPalette.background1)
                    .padding(vertical = 12.dp, horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                VerticalVolumeSlider(volume = volume) { AudioEffects.setVolume(it) }
            }
        }
    }
}

/** Barra vertical de volumen (0 abajo … 100 arriba). Se ajusta arrastrando o pulsando. */
@Composable
private fun VerticalVolumeSlider(volume: Int, onChange: (Int) -> Unit) {
    val (colorPalette) = LocalAppearance.current
    BoxWithConstraints(
        modifier = Modifier.width(20.dp).height(120.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onChange(((1f - (offset.y / size.height).coerceIn(0f, 1f)) * 100).roundToInt())
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    onChange(((1f - (change.position.y / size.height).coerceIn(0f, 1f)) * 100).roundToInt())
                }
            }
    ) {
        val trackHeight = maxHeight
        val frac = (volume / 100f).coerceIn(0f, 1f)
        // Carril de fondo.
        Box(
            Modifier.align(Alignment.Center).width(4.dp).fillMaxHeight()
                .clip(2.dp.roundedShape).background(colorPalette.background2)
        )
        // Relleno (desde abajo).
        Box(
            Modifier.align(Alignment.BottomCenter).width(4.dp).fillMaxHeight(frac)
                .clip(2.dp.roundedShape).background(colorPalette.accent)
        )
        // Tirador (se mueve dentro de [0, alto-12dp] para no salirse por arriba/abajo).
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset(y = (trackHeight - 12.dp) * (1f - frac))
                .size(12.dp).clip(CircleShape).background(colorPalette.accent)
        )
    }
}

/** Player a pantalla completa, con la disposición de ViTune (ClassicControls), sobre el [PlayerController]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullPlayer(onCollapse: () -> Unit) {
    val controller = LocalPlayerController.current ?: return
    val (colorPalette, typography, _, thumbnailShape) = LocalAppearance.current
    val menuState = LocalMenuState.current
    val navigator = LocalNavigator.current

    val item by controller.currentItem.collectAsState()
    // Si la cola se vacía con el player abierto, se colapsa: si no, el flag `playerExpanded` quedaba en true y
    // el siguiente tema reaparecía a pantalla completa sin pedirlo.
    val current = item ?: run {
        LaunchedEffect(Unit) { onCollapse() }
        return
    }
    val isPlaying by controller.isPlaying.collectAsState()
    val position by controller.positionMs.collectAsState()
    val duration by controller.durationMs.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    val error by controller.error.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }
    var lyricsExpanded by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    // Estado que publica el panel de letras para poder montar su menú desde la barra de arriba.
    var lyricsControl by remember(current.id) { mutableStateOf<LyricsControl?>(null) }

    // Al saltar a una emisora con la letra abierta, el panel se cierra: puede que no diga qué suena, y
    // entonces no hay letra que buscar.
    LaunchedEffect(current.id) { if (current.id.isRadio()) showLyrics = false }
    val likedAt by remember(current.id) { Database.likedAt(current.id) }.collectAsState(initial = null)

    // Carátula en alta resolución (Deezer keyless); si no hay, la de YouTube. `coverResolved` distingue
    // "aún resolviendo" (spinner) de "resuelto sin HD" (se usa la de YouTube).
    var hiResCover by remember(current.id) { mutableStateOf<String?>(null) }
    var coverResolved by remember(current.id) { mutableStateOf(false) }

    // En una radio la carátula la pone lo que esté sonando (ver `RadioNowPlaying`), no el tema: cambia sola
    // con cada canción. Si la emisora no manda metadatos, se queda la imagen que el usuario le puso.
    val liveArtwork by RadioNowPlaying.artwork.collectAsState()
    // En un directo solo hay letra que buscar si la emisora dice qué canción suena.
    val liveTitle by RadioNowPlaying.title.collectAsState()
    val hasLyrics = !current.id.isRadio() || !liveTitle.isNullOrBlank()

    LaunchedEffect(current.id) {
        coverResolved = false
        // Una emisora no tiene "carátula de tema" que resolver: preguntar por su nombre a Deezer solo
        // devolvería ruido, así que ni se intenta.
        hiResCover = if (current.id.isRadio()) null
        else CoverArt.forItem(current.id, current.artist, current.title, current.artworkUrl)
        coverResolved = true
    }

    if (showSleepTimer) SleepTimerDialog(
        controller = controller,
        onDismiss = { showSleepTimer = false }
    )
    if (showSpeedDialog) PlaybackSpeedDialog(
        controller = controller,
        currentSpeed = app.vigroove.desktop.data.PlayerPreferences.speed,
        onDismiss = { showSpeedDialog = false }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Overlay opaco a clics: consume los taps que no capture ningún control, para que un clic en una
            // zona vacía del reproductor NO atraviese a la pantalla de debajo (que reproduciría otro tema).
            .pointerInput(Unit) { detectTapGestures {} }
            .background(
                Brush.verticalGradient(
                    0.5f to colorPalette.background1,
                    1.0f to colorPalette.background0
                )
            )
            .padding(horizontal = 16.dp)
    ) {
        // Barra superior: botón para colapsar.
        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(20.dp.roundedShape).clickable(onClick = onCollapse),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(Res.drawable.chevron_down),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            VolumeControl()
            // Una radio no se puede descargar: se oculta en vez de dejar un botón que no hace nada.
            if (!current.id.isRadio()) DownloadButton(item = current)
            // Toggle: cola de reproducción.
            Box(
                modifier = Modifier.size(40.dp).clip(20.dp.roundedShape)
                    .clickable { showQueue = !showQueue; if (showQueue) showLyrics = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(Res.drawable.playlist),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (showQueue) colorPalette.accent else colorPalette.textSecondary),
                    modifier = Modifier.size(22.dp)
                )
            }
            // Toggle: alterna entre carátula y letra. Su menú ⋯ va DENTRO del panel de la letra (como en
            // el original); estuvo un rato en el clic derecho de este botón y era poco descubrible.
            // Con el panel abierto se queda siempre: es la única forma de volver a la carátula.
            if (hasLyrics || showLyrics) Box(
                modifier = Modifier.size(40.dp).clip(20.dp.roundedShape)
                    .clickable { showLyrics = !showLyrics; if (showLyrics) showQueue = false else lyricsExpanded = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(Res.drawable.text),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (showLyrics) colorPalette.accent else colorPalette.textSecondary),
                    modifier = Modifier.size(22.dp)
                )
            }
            // Menú del reproductor (•••): ir a álbum/artista, añadir a playlist, radio, me gusta, y —solo
            // desde aquí— temporizador de apagado y velocidad.
            Box(
                modifier = Modifier.size(40.dp).clip(20.dp.roundedShape)
                    .clickable {
                        menuState.display {
                            MediaItemMenu(
                                item = current,
                                onDismiss = menuState::hide,
                                onShowSleepTimer = { showSleepTimer = true },
                                onShowSpeedDialog = { showSpeedDialog = true }
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(Res.drawable.ellipsis_horizontal),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colorPalette.textSecondary),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Carátula grande: cuadrada y acotada al alto disponible (no tapa los controles en ventanas anchas).
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                showQueue -> PlayerQueue(modifier = Modifier.fillMaxSize())

                showLyrics -> LyricsPane(
                    coverUrl = liveArtwork ?: hiResCover ?: current.artworkUrl,
                    expanded = lyricsExpanded,
                    onToggleExpand = { lyricsExpanded = !lyricsExpanded },
                    onLyricsStateChange = { lyricsControl = it },
                    // El `clip` va en las DOS ramas: expandida también, que si no las esquinas salían
                    // cuadradas y cantaba al alternar entre una y otra.
                    modifier = if (lyricsExpanded) Modifier.fillMaxSize().clip(thumbnailShape)
                    else Modifier.fillMaxHeight().aspectRatio(1f).clip(thumbnailShape)
                )

                else -> Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(thumbnailShape)
                        // Clic → letra; doble-clic → me gusta. (Sin swipe horizontal: en escritorio, un arrastre
                        // al hacer clic cambiaba de tema sin querer.)
                        .pointerInput(current.id, hasLyrics) {
                            detectTapGestures(
                                onTap = { if (hasLyrics) showLyrics = true },
                                onDoubleTap = {
                                    Database.like(current.toSong(), if (likedAt == null) System.currentTimeMillis() else null)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Fondo borroso con la miniatura de baja resolución (instantáneo, sin salto brusco).
                    AsyncImage(
                        model = current.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(24.dp)
                    )
                    if (!coverResolved) {
                        // Mientras se resuelve la carátula HD: spinner sobre el fondo borroso.
                        LoadingSpinner(color = colorPalette.text)
                    } else {
                        // Carátula final (HD si existe, si no la de YouTube); spinner mientras descarga.
                        SubcomposeAsyncImage(
                            model = liveArtwork ?: hiResCover ?: current.artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                            loading = { LoadingSpinner(color = colorPalette.text) }
                        )
                    }
                }
            }
        }

        // Info + seek + botones. La disposición (Clásica/Moderna) la elige el ajuste; ver Controls.kt.
        Controls(
            controller = controller,
            current = current,
            isPlaying = isPlaying,
            position = position,
            duration = duration,
            repeatMode = repeatMode,
            likedAt = likedAt,
            hasError = error != null,
            onArtistClick = { artistId ->
                navigator.push(Destination.Artist(artistId)); onCollapse()
            }
        )

        Spacer(Modifier.height(20.dp))
    }
}

/**
 * Panel de letra: se muestra sobre la portada DIFUMINADA con overlay oscuro. Ocupa el cuadrado de la
 * portada por defecto y, con el botón de esquina, se agranda (o vuelve a cuadrado).
 */
@Composable
private fun LyricsPane(
    coverUrl: String?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onLyricsStateChange: (LyricsControl) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette
    val menuState = LocalMenuState.current
    // El panel publica su estado hacia arriba Y lo guarda aquí, que es donde vive su botón de menú.
    var control by remember { mutableStateOf<LyricsControl?>(null) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().blur(24.dp)
        )
        Box(modifier = Modifier.matchParentSize().background(colorPalette.overlay))
        Lyrics(
            modifier = Modifier.fillMaxSize(),
            onStateChange = { control = it; onLyricsStateChange(it) }
        )
        // Botón de esquina: expandir a "grande" / colapsar a cuadrado.
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .size(36.dp)
                .clip(18.dp.roundedShape)
                .clickable(onClick = onToggleExpand),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(if (expanded) Res.drawable.chevron_down else Res.drawable.expand),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(20.dp)
            )
        }
        // Menú de la letra (editar / re-descargar / elegir de LRCLIB / desfase…). Va aquí dentro y con su
        // propio botón, como en el original.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(36.dp)
                .clip(18.dp.roundedShape)
                .clickable(enabled = control != null) {
                    control?.let { ctl -> menuState.display { LyricsMenu(control = ctl, onDismiss = menuState::hide) } }
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(Res.drawable.ellipsis_horizontal),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Spinner circular (arco girando) para el estado de carga de la carátula. */
@Composable
private fun LoadingSpinner(color: Color, modifier: Modifier = Modifier) {
    val angle by rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "angle"
    )
    Canvas(modifier = modifier.size(36.dp)) {
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 90f,
            useCenter = false,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
internal fun IconControl(
    icon: org.jetbrains.compose.resources.DrawableResource,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(24.dp).clickable(onClick = onClick)
        )
    }
}

/**
 * Indicador de emisión EN DIRECTO: sustituye a la barra cuando lo que suena es una radio.
 *
 * Una barra al 0% que nunca avanza es peor que no tener barra: parece que la app se ha colgado. Aquí se
 * dice lo que pasa —está sonando en directo— con un punto que late mientras suena.
 */
@Composable
internal fun LiveIndicator(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val (colorPalette, typography) = LocalAppearance.current
    val alpha by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 1f,
        targetValue = if (isPlaying) 0.25f else 1f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "livePulse"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer { this.alpha = alpha }
                .background(colorPalette.accent, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = stringResource(Res.string.live),
            style = typography.xxs.semiBold.copy(color = colorPalette.textSecondary)
        )
    }
}

@Composable
internal fun SeekBar(
    position: Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    var widthPx by remember { mutableStateOf(1) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }

    // Posición interpolada por frames: la barra avanza suave en vez de a saltos de los eventos de VLC.
    val smoothPosition = rememberSmoothPosition(position, duration, isPlaying)
    val progress = scrubbing ?: if (duration > 0) (smoothPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f

    // Onda animada (fase 0→1 cada 2s, lineal), con amplitud 0 cuando se arrastra o no suena (se aplana).
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)),
        label = "phase"
    )
    val amplitude by animateDpAsState(
        targetValue = if (isPlaying && scrubbing == null && app.vigroove.desktop.data.PlayerPreferences.wavySeekBar) 3.dp else 0.dp,
        label = "amplitude"
    )
    // Tirador: pastilla vertical de 5dp de ancho que CRECE al arrastrar (15→20dp), como el original.
    val scrubberHeight by animateDpAsState(
        targetValue = if (scrubbing != null) 20.dp else 15.dp,
        label = "scrubberHeight"
    )

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        if (duration > 0) onSeek((offset.x / widthPx * duration).toLong().coerceIn(0, duration))
                    }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scrubbing?.let { if (duration > 0) onSeek((it * duration).toLong()) }
                            scrubbing = null
                        },
                        onDragCancel = { scrubbing = null }
                    ) { change, _ ->
                        scrubbing = (change.position.x / widthPx).coerceIn(0f, 1f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                val midY = size.height / 2f
                val progressX = size.width * progress
                val stroke = 3.dp.toPx()
                val ampPx = amplitude.toPx()

                // Parte NO reproducida: barra REDONDEADA de 6dp (el original usa un Spacer de 6dp con
                // `shape`; aquí, al ir todo por Canvas, es el mismo rectángulo redondeado dibujado).
                val trackHeight = 6.dp.toPx()
                drawRoundRect(
                    color = colorPalette.background2,
                    topLeft = Offset(progressX, midY - trackHeight / 2f),
                    size = Size(width = size.width - progressX, height = trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f)
                )

                // Parte reproducida: onda sinusoidal (o recta si está aplanada).
                if (ampPx > 0.5f && progressX > 1f) {
                    val scale = 8.dp.toPx()
                    val tau = phase * 2f * PI.toFloat()
                    val path = Path().apply {
                        moveTo(0f, midY + sin(tau) * ampPx)
                        var x = 0f
                        while (x < progressX) {
                            lineTo(x, midY + sin(x / scale + tau) * ampPx)
                            x += 2f
                        }
                        lineTo(progressX, midY + sin(progressX / scale + tau) * ampPx)
                    }
                    drawPath(path = path, color = colorPalette.text, style = Stroke(width = stroke, cap = StrokeCap.Round))
                } else {
                    drawLine(
                        color = colorPalette.text,
                        start = Offset(0f, midY),
                        end = Offset(progressX, midY),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }

                // Tirador: pastilla de 5dp de ancho con las puntas redondeadas (antes: círculo de 12dp).
                val scrubberWidth = 5.dp.toPx()
                val scrubberHeightPx = scrubberHeight.toPx()
                drawRoundRect(
                    color = colorPalette.text,
                    topLeft = Offset(
                        x = progressX - scrubberWidth / 2f,
                        y = midY - scrubberHeightPx / 2f
                    ),
                    size = Size(width = scrubberWidth, height = scrubberHeightPx),
                    cornerRadius = CornerRadius(scrubberWidth / 2f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // `xxs.semiBold` (color de texto normal), como el original; era `xxs.secondary` → más apagado.
            BasicText(text = formatMs(smoothPosition), style = typography.xxs.semiBold)
            BasicText(text = formatMs(duration), style = typography.xxs.semiBold)
        }
    }
}
