package app.vigroove.android.ui.components.themed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.dp
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_up
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.surface
import app.vigroove.core.ui.utils.roundedShape
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * FAB de ViTune: [PrimaryFabButton] cuadrado-redondeado (62dp, fondo `surface`, icono tintado `text`)
 * abajo-derecha, con un botón secundario circular de "scroll-to-top" (`chevron_up`, 48dp) que
 * aparece cuando la lista está desplazada. Compatible con los llamadores que solo pasan icon+onClick.
 *
 * El scroll-to-top se muestra con [AnimatedVisibility] (no `if`): al pulsarlo y volver arriba el botón
 * deja de estar "desplazado", pero AnimatedVisibility mantiene el nodo durante la salida en vez de
 * descartarlo en medio del clic (lo que provocaba un `ClassCastException` espurio en escritorio).
 */
@Composable
fun FloatingActionsContainerWithScrollToTop(
    lazyListState: LazyListState? = null,
    lazyGridState: LazyGridState? = null,
    scrollState: ScrollState? = null,
    icon: DrawableResource? = null,
    visible: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()

    val scrolled by remember(lazyListState, lazyGridState, scrollState) {
        derivedStateOf {
            when {
                lazyListState != null ->
                    lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0
                lazyGridState != null ->
                    lazyGridState.firstVisibleItemIndex > 0 || lazyGridState.firstVisibleItemScrollOffset > 0
                scrollState != null -> scrollState.value > 0
                else -> false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AnimatedVisibility(visible = scrolled, enter = fadeIn(), exit = fadeOut()) {
                SecondaryFabButton(icon = Res.drawable.chevron_up) {
                    scope.launch {
                        // `runCatching` por llamada: bajo densidad fraccionaria, `animateScroll*` lanza un
                        // `ClassCastException` (Float→Unit) espurio AL RESUMIR la corrutina (la animación ya se
                        // completó). Se atrapa aquí, en el hilo de flush, para que el scroll funcione sin romper
                        // la recomposición (si escapase congelaría la UI). Ver roadmap (crash scroll-to-top).
                        runCatching { lazyListState?.animateScrollToItem(0) }
                        runCatching { lazyGridState?.animateScrollToItem(0) }
                        runCatching { scrollState?.animateScrollTo(0) }
                    }
                }
            }
            if (icon != null && onClick != null) {
                // `visible` lo usa la cola para esconder el FAB mientras arrastras un tema (como el
                // original). Va por AnimatedVisibility, no por `if`, por el mismo motivo que el de arriba.
                AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
                    PrimaryFabButton(icon = icon, onClick = onClick)
                }
            }
        }
    }
}

@Composable
private fun PrimaryFabButton(icon: DrawableResource, onClick: () -> Unit) {
    val (colorPalette) = LocalAppearance.current
    Box(
        modifier = Modifier
            .clip(16.dp.roundedShape)
            .clickable(onClick = onClick)
            .background(colorPalette.surface)
            .size(62.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SecondaryFabButton(icon: DrawableResource, onClick: () -> Unit) {
    val (colorPalette) = LocalAppearance.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .background(colorPalette.surface)
            .size(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier.size(18.dp)
        )
    }
}
