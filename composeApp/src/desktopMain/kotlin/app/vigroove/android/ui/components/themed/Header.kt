package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.FadingRow
import app.vigroove.android.utils.medium
import app.vigroove.core.ui.Dimensions
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.core.ui.shimmer
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.random.Random

private const val MIN_TITLE_SCALE = 0.7f

@Composable
fun Header(
    title: String,
    modifier: Modifier = Modifier,
    actionsContent: @Composable RowScope.() -> Unit = {}
) = Header(
    modifier = modifier,
    titleContent = { HeaderTitle(title) },
    actionsContent = actionsContent
)

/** El título, algo más pequeño si así cabe entero. Si ni con esas, se desliza. */
@Composable
private fun HeaderTitle(title: String) = BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
    val style = LocalAppearance.current.typography.xxl.medium
    val measurer = rememberTextMeasurer()
    val width = remember(title, style, measurer) {
        measurer.measure(text = title, style = style, maxLines = 1, softWrap = false).size.width
    }
    // El 2 % de margen es por los redondeos: con uno justo, faltaría un píxel y se desvanecería la última letra.
    val scale = (constraints.maxWidth * 0.98f / width.coerceAtLeast(1)).coerceIn(MIN_TITLE_SCALE, 1f)

    FadingRow {
        BasicText(
            text = title,
            style = style.copy(fontSize = style.fontSize * scale),
            maxLines = 1
        )
    }
}

@Composable
fun Header(
    titleContent: @Composable () -> Unit,
    actionsContent: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier
) = Box(
    contentAlignment = Alignment.CenterEnd,
    modifier = modifier
        .padding(horizontal = 16.dp)
        .height(Dimensions.items.headerHeight)
        .fillMaxWidth()
) {
    titleContent()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .heightIn(min = 48.dp),
        content = actionsContent
    )
}

@Composable
fun HeaderPlaceholder(modifier: Modifier = Modifier) = Box(
    contentAlignment = Alignment.CenterEnd,
    modifier = modifier
        .padding(horizontal = 16.dp)
        .height(Dimensions.items.headerHeight)
        .fillMaxWidth()
) {
    val (colorPalette, typography) = LocalAppearance.current
    val text = remember { List(Random.nextInt(4, 16)) { " " }.joinToString(separator = "") }

    Box(
        modifier = Modifier
            .background(colorPalette.shimmer)
            .fillMaxWidth(remember { 0.25f + Random.nextFloat() * 0.5f })
    ) {
        BasicText(
            text = text,
            style = typography.xxl.medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Botón de icono de cabecera (como `HeaderIconButton` de ViTune). */
@Composable
fun HeaderIconButton(
    icon: DrawableResource,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(if (enabled) color else color.copy(alpha = 0.4f)),
        modifier = modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(all = 4.dp)
            .size(18.dp)
    )
}
