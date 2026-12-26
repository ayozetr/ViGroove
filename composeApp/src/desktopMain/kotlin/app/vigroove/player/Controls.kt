package app.vigroove.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.align
import app.vigroove.android.utils.bold
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.explicit
import app.vigroove.composeapp.generated.resources.heart
import app.vigroove.composeapp.generated.resources.heart_outline
import app.vigroove.composeapp.generated.resources.pause
import app.vigroove.composeapp.generated.resources.play
import app.vigroove.composeapp.generated.resources.play_skip_back
import app.vigroove.composeapp.generated.resources.play_skip_forward
import app.vigroove.composeapp.generated.resources.repeat
import app.vigroove.composeapp.generated.resources.repeat_on
import app.vigroove.core.data.isRadio
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.favoritesIcon
import app.vigroove.core.ui.utils.roundedShape
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.PlayerPreferences
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

/** Desplazamiento del icono al pulsar un botón de saltar (el original lo llama `DefaultOffset`). */
private val DefaultOffset = 6.dp

/**
 * Controles del reproductor: info del tema + barra de progreso + botones.
 *
 * **Los dos layouts son del original** (`ui/screens/player/Controls.kt`), que trae ambos y su selector en
 * Ajustes → Apariencia. La única diferencia con arriba es el default: aquí es [PlayerPreferences.PlayerLayout.Classic]
 * y en el original [PlayerPreferences.PlayerLayout.New] — decisión deliberada del usuario.
 *
 * Lo que NO cambia entre layouts (miniatura, fondo, cola, letras) vive en `FullPlayer`.
 */
@Composable
fun ColumnScope.Controls(
    controller: PlayerController,
    current: PlayableItem,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    repeatMode: RepeatMode,
    likedAt: Long?,
    hasError: Boolean,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // El play cuadra sus esquinas al sonar y se redondea al pausar (32dp = círculo sobre 64dp de lado).
    val playButtonRadius by animateDpAsState(
        targetValue = if (isPlaying) 16.dp else 32.dp,
        animationSpec = tween(durationMillis = 100, easing = LinearEasing),
        label = "playButtonRadius"
    )

    val setLikedAt: (Long?) -> Unit = { Database.like(current.toSong(), it) }

    when (PlayerPreferences.playerLayout) {
        PlayerPreferences.PlayerLayout.Classic -> ClassicControls(
            controller = controller,
            current = current,
            isPlaying = isPlaying,
            position = position,
            duration = duration,
            repeatMode = repeatMode,
            likedAt = likedAt,
            setLikedAt = setLikedAt,
            hasError = hasError,
            onArtistClick = onArtistClick,
            playButtonRadius = playButtonRadius,
            modifier = modifier
        )

        PlayerPreferences.PlayerLayout.New -> ModernControls(
            controller = controller,
            current = current,
            isPlaying = isPlaying,
            position = position,
            duration = duration,
            likedAt = likedAt,
            setLikedAt = setLikedAt,
            hasError = hasError,
            onArtistClick = onArtistClick,
            playButtonRadius = playButtonRadius,
            modifier = modifier
        )
    }
}

/** Seek ancho arriba y una fila de 5 iconos: ♥ / ◁ / play cuadrado / ▷ / repetición. */
@Composable
private fun ColumnScope.ClassicControls(
    controller: PlayerController,
    current: PlayableItem,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    repeatMode: RepeatMode,
    likedAt: Long?,
    setLikedAt: (Long?) -> Unit,
    hasError: Boolean,
    onArtistClick: (String) -> Unit,
    playButtonRadius: Dp,
    modifier: Modifier = Modifier
) {
    val (colorPalette) = LocalAppearance.current

    MediaInfo(current = current, hasError = hasError, onArtistClick = onArtistClick, modifier = modifier)

    Spacer(Modifier.height(20.dp))

    // En un directo no hay nada que recorrer: se enseña el indicador en vez de una barra clavada al 0%.
    if (current?.id?.isRadio() == true) LiveIndicator(
        isPlaying = isPlaying,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)
    ) else SeekBar(
        position = position,
        duration = duration,
        onSeek = controller::seekTo,
        isPlaying = isPlaying,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)
    )

    Spacer(Modifier.height(20.dp))

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // El corazón no sale en un directo: una emisora no se marca como favorita (la lista de emisoras ES
        // su propia colección), y dejar el botón puesto sin efecto es peor que no tenerlo — se pulsa, no
        // pasa nada y parece roto. Se deja el hueco vacío para no descolocar el resto de la fila.
        if (current.id.isRadio()) Spacer(Modifier.weight(1f))
        else IconControl(
            icon = if (likedAt == null) Res.drawable.heart_outline else Res.drawable.heart,
            // Rojo SIEMPRE (`favoritesIcon`), como el original: al dar like cambia el relleno del icono,
            // no su color. Antes salía blanco sin marcar y parecía otro botón distinto.
            tint = colorPalette.favoritesIcon,
            onClick = { setLikedAt(if (likedAt == null) System.currentTimeMillis() else null) },
            modifier = Modifier.weight(1f)
        )

        IconControl(Res.drawable.play_skip_back, colorPalette.text, controller::previous, Modifier.weight(1f))

        Spacer(Modifier.width(8.dp))
        PlayButton(
            radius = playButtonRadius,
            isPlaying = isPlaying,
            onClick = controller::playPause,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.width(8.dp))

        IconControl(Res.drawable.play_skip_forward, colorPalette.text, controller::next, Modifier.weight(1f))

        IconControl(
            icon = if (repeatMode == RepeatMode.ONE) Res.drawable.repeat_on else Res.drawable.repeat,
            tint = if (repeatMode == RepeatMode.OFF) colorPalette.textDisabled else colorPalette.accent,
            onClick = {
                controller.setRepeatMode(
                    when (repeatMode) {
                        RepeatMode.OFF -> RepeatMode.ALL
                        RepeatMode.ALL -> RepeatMode.ONE
                        RepeatMode.ONE -> RepeatMode.OFF
                    }
                )
            },
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Play en **barra ancha** entre ◁ y ▷, y el seek en su propia fila con el ♥ a la izquierda.
 * Con [PlayerPreferences.showLike] apagado, el ♥ desaparece y el "anterior" ocupa su sitio.
 */
@Composable
private fun ColumnScope.ModernControls(
    controller: PlayerController,
    current: PlayableItem,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    likedAt: Long?,
    setLikedAt: (Long?) -> Unit,
    hasError: Boolean,
    onArtistClick: (String) -> Unit,
    playButtonRadius: Dp,
    modifier: Modifier = Modifier,
    controlHeight: Dp = 64.dp
) {
    val (colorPalette) = LocalAppearance.current
    val showLike = PlayerPreferences.showLike

    val previousButtonContent: @Composable RowScope.() -> Unit = {
        SkipButton(
            icon = Res.drawable.play_skip_back,
            onClick = controller::previous,
            modifier = Modifier.weight(1f),
            offsetOnPress = -DefaultOffset
        )
    }

    MediaInfo(current = current, hasError = hasError, onArtistClick = onArtistClick, modifier = modifier)

    Spacer(Modifier.height(20.dp))

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (showLike) 4.dp else 8.dp)
    ) {
        if (showLike) previousButtonContent()
        PlayButton(
            radius = playButtonRadius,
            isPlaying = isPlaying,
            onClick = controller::playPause,
            modifier = Modifier
                .height(controlHeight)
                .weight(if (showLike) 3f else 4f)
        )
        SkipButton(
            icon = Res.drawable.play_skip_forward,
            onClick = controller::next,
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(Modifier.height(20.dp))

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // En directo se cae al botón "anterior", que es la misma solución que usa el ajuste de ocultar el like.
        if (showLike && !current.id.isRadio()) BigIconButton(
            icon = if (likedAt == null) Res.drawable.heart_outline else Res.drawable.heart,
            tint = colorPalette.favoritesIcon,
            onClick = { setLikedAt(if (likedAt == null) System.currentTimeMillis() else null) },
            modifier = Modifier.weight(1f)
        ) else previousButtonContent()

        Column(modifier = Modifier.weight(4f)) {
            SeekBar(
                position = position,
                duration = duration,
                onSeek = controller::seekTo,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Título + artista (clicable) + badge explicit + aviso de error. Común a los dos layouts. */
@Composable
private fun MediaInfo(
    current: PlayableItem,
    hasError: Boolean,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    // En una radio, lo que suena viene de los metadatos ICY del propio stream (ver `RadioNowPlaying`).
    // Se enseña ESO como título y el nombre de la emisora debajo, que es el orden que espera quien escucha
    // la radio: importa la canción, y la emisora es el contexto.
    val isLive = current.id.isRadio()
    val liveTitle by RadioNowPlaying.title.collectAsState()

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BasicText(
            text = if (isLive) liveTitle ?: current.title.orEmpty() else current.title.orEmpty(),
            style = typography.l.bold.align(TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))

        // Con título en directo, la emisora pasa a segunda línea; sin él, no se repite el nombre dos veces.
        if (isLive) {
            if (liveTitle != null) BasicText(
                text = current.title.orEmpty(),
                style = typography.s.semiBold.secondary.align(TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasError) {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "Playback error — couldn't load this track",
                    style = typography.xs.align(TextAlign.Center).copy(color = colorPalette.red)
                )
            }
            return@Column
        }

        val artistId = current.artistId
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicText(
                text = current.artist.orEmpty(),
                style = typography.s.semiBold.secondary.align(TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = (
                    if (artistId != null) Modifier.clickable { onArtistClick(artistId) } else Modifier
                    ).weight(1f, fill = false)
            )
            // Badge DESPUÉS del artista y a 15dp, como el original. Antes iba delante del título y a 16dp:
            // lo primero que leías de un tema explícito era la "E".
            if (current.explicit) {
                Spacer(Modifier.width(4.dp))
                Image(
                    painter = painterResource(Res.drawable.explicit),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        if (hasError) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "Playback error — couldn't load this track",
                style = typography.xs.align(TextAlign.Center).copy(color = colorPalette.red)
            )
        }
    }
}

/** Botón de play/pausa: cuadrado en el Clásico, barra ancha en el Moderno (lo decide el `modifier`). */
@Composable
private fun PlayButton(
    radius: Dp,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette) = LocalAppearance.current

    Box(
        modifier = modifier
            .clip(radius.roundedShape)
            .clickable(onClick = onClick)
            .background(colorPalette.background2),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(if (isPlaying) Res.drawable.pause else Res.drawable.play),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier.size(28.dp)
        )
    }
}

/** Saltar atrás/adelante: el icono se DESPLAZA mientras lo pulsas, como en el original. */
@Composable
private fun SkipButton(
    icon: DrawableResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    offsetOnPress: Dp = DefaultOffset
) {
    val (colorPalette) = LocalAppearance.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offset by animateDpAsState(
        targetValue = if (pressed) offsetOnPress else 0.dp,
        label = "skipOffset"
    )

    Box(
        modifier = modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier
                .size(24.dp)
                .offset { IntOffset(x = offset.roundToPx(), y = 0) }
        )
    }
}

/** Botón de icono a toda la celda (el ♥ del layout Moderno). */
@Composable
private fun BigIconButton(
    icon: DrawableResource,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(24.dp)
        )
    }
}
