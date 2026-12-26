package app.vigroove.android.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection.Companion.Left
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection.Companion.Right
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import app.vigroove.android.Database
import app.vigroove.android.LocalPlayerServiceBinder
import app.vigroove.android.R
import app.vigroove.android.preferences.PlayerPreferences
import app.vigroove.android.service.LoginRequiredException
import app.vigroove.android.service.PlayableFormatNotFoundException
import app.vigroove.android.service.RestrictedVideoException
import app.vigroove.android.service.UnplayableException
import app.vigroove.android.service.UnreachableSourceException
import app.vigroove.android.service.VideoIdMismatchException
import app.vigroove.android.service.isLocal
import app.vigroove.android.ui.modifiers.onSwipe
import app.vigroove.android.utils.CoverArt
import app.vigroove.android.utils.findCause
import app.vigroove.android.utils.forceSeekToNext
import app.vigroove.android.utils.forceSeekToPrevious
import app.vigroove.android.utils.isInPip
import app.vigroove.android.utils.thumbnail
import app.vigroove.android.utils.windowState
import app.vigroove.core.data.isRadio
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.px
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

/** Tope del texto crudo de una excepción en pantalla: lo justo para identificarla, no una traza. */
private const val MAX_ERROR_DETAIL = 120

@Composable
fun Thumbnail(
    isShowingLyrics: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    isShowingStatsForNerds: Boolean,
    onShowStatsForNerds: (Boolean) -> Unit,
    onOpenDialog: () -> Unit,
    likedAt: Long?,
    setLikedAt: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.FillWidth,
    shouldShowSynchronizedLyrics: Boolean = PlayerPreferences.isShowingSynchronizedLyrics,
    setShouldShowSynchronizedLyrics: (Boolean) -> Unit = {
        PlayerPreferences.isShowingSynchronizedLyrics = it
    },
    showLyricsControls: Boolean = true
) {
    val binder = LocalPlayerServiceBinder.current
    val (colorPalette, _, _, thumbnailShape) = LocalAppearance.current

    val (window, error) = windowState()

    val coroutineScope = rememberCoroutineScope()
    val currentLikedAt by rememberUpdatedState(likedAt)
    val currentSetLikedAt by rememberUpdatedState(setLikedAt)
    val transitionState = remember { SeekableTransitionState(false) }
    val transition = rememberTransition(transitionState)
    val opacity by transition.animateFloat(label = "") { if (it) 1f else 0f }
    val scale by transition.animateFloat(
        label = "",
        transitionSpec = {
            spring(dampingRatio = Spring.DampingRatioLowBouncy)
        }
    ) { if (it) 1f else 0f }
    val isInPip = isInPip()

    AnimatedContent(
        targetState = window,
        transitionSpec = {
            val duration = 500
            val initial = initialState
            val target = targetState

            if (initial == null || target == null) return@AnimatedContent ContentTransform(
                targetContentEnter = fadeIn(tween(duration)),
                initialContentExit = fadeOut(tween(duration)),
                sizeTransform = null
            )

            val sizeTransform = SizeTransform(clip = false) { _, _ ->
                tween(durationMillis = duration, delayMillis = duration)
            }

            val direction = if (target.firstPeriodIndex < initial.firstPeriodIndex) Right else Left

            ContentTransform(
                targetContentEnter = slideIntoContainer(direction, tween(duration)) +
                    fadeIn(tween(duration)) +
                    scaleIn(tween(duration), 0.85f),
                initialContentExit = slideOutOfContainer(direction, tween(duration)) +
                    fadeOut(tween(duration)) +
                    scaleOut(tween(duration), 0.85f),
                sizeTransform = sizeTransform
            )
        },
        modifier = modifier.onSwipe(
            onSwipeLeft = {
                binder?.player?.forceSeekToNext()
            },
            onSwipeRight = {
                binder?.player?.forceSeekToPrevious(seekToStart = false)
            }
        ),
        contentAlignment = Alignment.Center,
        label = ""
    ) { currentWindow ->
        val shadowElevation by animateDpAsState(
            targetValue = if (window == currentWindow) 8.dp else 0.dp,
            animationSpec = tween(
                durationMillis = 500,
                easing = LinearEasing
            ),
            label = ""
        )
        val blurRadius by animateDpAsState(
            targetValue = if (isShowingLyrics || error != null || isShowingStatsForNerds) 8.dp else 0.dp,
            animationSpec = tween(500),
            label = ""
        )

        if (currentWindow != null) Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(if (isInPip) RectangleShape else thumbnailShape)
                .shadow(
                    elevation = shadowElevation,
                    shape = thumbnailShape,
                    clip = false
                )
        ) {
            var height by remember { mutableIntStateOf(0) }

            // Miniatura que ya trae el tema (YouTube, reescalada). Es el punto de partida y el fallback.
            // `.px` es @Composable, así que el tamaño se calcula aquí (no dentro del LaunchedEffect).
            val coverSize = (Dimensions.thumbnails.player.song - 64.dp).px
            val bundledThumbnail = currentWindow.mediaItem.mediaMetadata.artworkUri
                ?.toString()?.thumbnail(coverSize)

            // Se resuelve la mejor portada con CoverArt: si la propia del tema es reescalable (YouTube
            // Music) esa gana; Deezer (1000×1000) solo entra si la propia es una miniatura cruda no
            // reescalable — así no se pisa la carátula correcta con la de un recopilatorio ajeno.
            // La clave incluye la portada del `MediaItem`, no solo su id: en una radio el id NO cambia al
            // cambiar de canción —es siempre la misma emisora— y con la clave anterior la carátula se
            // quedaba congelada en la del primer tema durante toda la emisión.
            val artworkKey = currentWindow.mediaItem.mediaMetadata.artworkUri
            var cover by remember(currentWindow.mediaItem.mediaId, artworkKey) {
                mutableStateOf(bundledThumbnail)
            }
            LaunchedEffect(currentWindow.mediaItem.mediaId, artworkKey) {
                val metadata = currentWindow.mediaItem.mediaMetadata
                // Álbum del tema (de la BD): su portada manda, como en el escritorio (p. ej. "Linda Eh" →
                // portada de "Esta De Moda"). Si el tema no está mapeado a un álbum, se usa la de la metadata.
                val album = withContext(Dispatchers.IO) {
                    Database.albumOfSong(currentWindow.mediaItem.mediaId)
                }
                cover = CoverArt.resolve(
                    artworkUri = metadata.artworkUri?.toString(),
                    artist = metadata.artist?.toString(),
                    title = metadata.title?.toString(),
                    size = coverSize,
                    albumTitle = album?.title ?: metadata.albumTitle?.toString(),
                    albumArtist = album?.authorsText ?: metadata.artist?.toString(),
                    // En una radio la portada ya la resolvió `RadioNowPlaying` desde el título ICY; buscarla
                    // otra vez aquí mandaría a Deezer el nombre de la emisora como artista.
                    allowRemoteLookup = !currentWindow.mediaItem.isLocal &&
                        !currentWindow.mediaItem.mediaId.isRadio()
                )
            }

            AsyncImage(
                model = cover,
                placeholder = painterResource(id = R.drawable.ic_launcher_foreground),
                error = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onShowLyrics(true) },
                            onLongPress = { onShowStatsForNerds(true) },
                            onDoubleTap = {
                                if (currentLikedAt == null) currentSetLikedAt(System.currentTimeMillis())

                                coroutineScope.launch {
                                    val spec = tween<Float>(durationMillis = 500)
                                    transitionState.animateTo(true, spec)
                                    transitionState.animateTo(false, spec)
                                }
                            }
                        )
                    }
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .background(colorPalette.background0)
                    .let {
                        if (blurRadius == 0.dp) it else it.blur(radius = blurRadius)
                    }
                    .animateContentSize()
                    .onGloballyPositioned { coords ->
                        coords.size.height.let { if (it > 0) height = it }
                    }
            )

            Lyrics(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = isShowingLyrics && error == null,
                onDismiss = { onShowLyrics(false) },
                ensureSongInserted = { Database.insert(currentWindow.mediaItem) },
                mediaMetadataProvider = currentWindow.mediaItem::mediaMetadata,
                durationProvider = { binder?.player?.duration ?: C.TIME_UNSET },
                onOpenDialog = onOpenDialog,
                modifier = Modifier.height(height.px.dp),
                shouldShowSynchronizedLyrics = shouldShowSynchronizedLyrics &&
                    !currentWindow.mediaItem.mediaId.isRadio(),
                setShouldShowSynchronizedLyrics = setShouldShowSynchronizedLyrics,
                showControls = showLyricsControls
            )

            StatsForNerds(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = isShowingStatsForNerds && error == null,
                onDismiss = { onShowStatsForNerds(false) },
                modifier = Modifier.height(height.px.dp)
            )

            Image(
                painter = painterResource(R.drawable.heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.accent),
                modifier = Modifier
                    .fillMaxSize(0.5f)
                    .aspectRatio(1f)
                    .align(Alignment.Center)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        alpha = opacity,
                        shadowElevation = 8.dp.px.toFloat()
                    )
            )

            PlaybackError(
                isDisplayed = error != null,
                messageProvider = {
                    val responseCode = error?.findCause<InvalidResponseCodeException>()?.responseCode

                    if (currentWindow.mediaItem.isLocal) stringResource(R.string.error_local_music_deleted)
                    else when {
                        error?.findCause<UnresolvedAddressException>() != null ||
                            error?.findCause<UnknownHostException>() != null ||
                            error?.findCause<SocketTimeoutException>() != null ||
                            error?.findCause<UnreachableSourceException>() != null ->
                            stringResource(R.string.error_network)

                        error?.findCause<PlayableFormatNotFoundException>() != null ->
                            stringResource(R.string.error_unplayable)

                        error?.findCause<UnplayableException>() != null ->
                            stringResource(R.string.error_source_deleted)

                        error?.findCause<LoginRequiredException>() != null ||
                            error?.findCause<RestrictedVideoException>() != null ->
                            stringResource(R.string.error_server_restrictions)

                        error?.findCause<VideoIdMismatchException>() != null ->
                            stringResource(R.string.error_id_mismatch)

                        // Lo que sigue vale para todo, pero se añadió por las radios: su URL la elige el
                        // usuario, así que el fallo casi siempre es de ESE servidor —caído, mudado, o
                        // sirviendo algo que no es audio— y "error desconocido" no deja ni empezar a
                        // mirarlo. Con el código de respuesta delante se sabe si la emisora ya no existe
                        // (404), si te está bloqueando (403) o si es el formato lo que no encaja.
                        responseCode != null ->
                            stringResource(R.string.format_error_response_code, responseCode)

                        error?.findCause<UnrecognizedInputFormatException>() != null ||
                            error?.findCause<ParserException>() != null ->
                            stringResource(R.string.error_unsupported_stream)

                        else -> {
                            // La causa del fondo es la que dice qué ha pasado; las de encima solo envuelven.
                            val detail = generateSequence(error?.cause) { it.cause }.lastOrNull()
                            if (detail == null) stringResource(R.string.error_unknown_playback)
                            else stringResource(
                                R.string.format_error_detail,
                                detail.message?.take(MAX_ERROR_DETAIL)
                                    ?: detail::class.java.simpleName
                            )
                        }
                    }
                },
                onDismiss = { binder?.player?.prepare() },
                modifier = Modifier.height(height.px.dp)
            )
        }
    }
}
