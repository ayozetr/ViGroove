package app.vigroove.android.ui.components.themed

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import app.vigroove.android.utils.center
import app.vigroove.android.utils.color
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.utils.roundedShape
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

data class HomeTab(val title: StringResource, val icon: DrawableResource)

/**
 * NavigationRail de escritorio: réplica fiel de la barra vertical de ViTune (icono de ajustes arriba +
 * pestañas con etiqueta rotada e icono animado). Se omite la edición de pestañas (long-press) del original.
 */
@Composable
fun NavigationRailDesktop(
    topIcon: DrawableResource,
    onTopIconClick: () -> Unit,
    tabIndex: Int,
    onTabIndexChange: (Int) -> Unit,
    tabs: List<HomeTab>,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.verticalScroll(rememberScrollState())
    ) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.size(
                width = Dimensions.navigationRail.width,
                height = Dimensions.items.headerHeight
            )
        ) {
            Image(
                painter = painterResource(topIcon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.textSecondary),
                modifier = Modifier
                    .offset(x = Dimensions.navigationRail.iconOffset, y = 48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTopIconClick)
                    .padding(all = 12.dp)
                    .size(22.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.width(Dimensions.navigationRail.width)
        ) {
            val transition = updateTransition(targetState = tabIndex, label = null)

            tabs.fastForEachIndexed { index, tab ->
                val dothAlpha by transition.animateFloat(label = "") { if (it == index) 1f else 0f }
                val textColor by transition.animateColor(label = "") {
                    if (it == index) colorPalette.text else colorPalette.textDisabled
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(24.dp.roundedShape)
                        .clickable { onTabIndexChange(index) }
                        .padding(horizontal = 8.dp)
                ) {
                    Image(
                        painter = painterResource(tab.icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colorPalette.text),
                        modifier = Modifier
                            .vertical()
                            .graphicsLayer {
                                alpha = dothAlpha
                                translationX = (1f - dothAlpha) * -48.dp.toPx()
                                rotationZ = -90f
                            }
                            .size(Dimensions.navigationRail.iconOffset * 2)
                    )
                    BasicText(
                        text = stringResource(tab.title),
                        style = typography.xs.semiBold.center.color(textColor),
                        modifier = Modifier
                            .vertical()
                            .rotate(-90f)
                            .padding(horizontal = 16.dp),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

private fun Modifier.vertical() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = Int.MAX_VALUE))
    layout(placeable.height, placeable.width) {
        placeable.place(
            x = -(placeable.width / 2 - placeable.height / 2),
            y = -(placeable.height / 2 - placeable.width / 2)
        )
    }
}
