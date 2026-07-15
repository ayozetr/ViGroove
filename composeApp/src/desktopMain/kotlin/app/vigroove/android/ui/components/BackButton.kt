package app.vigroove.android.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.dp
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.core.ui.LocalAppearance
import org.jetbrains.compose.resources.painterResource

@Composable
fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val (colorPalette) = LocalAppearance.current
    Image(
        painter = painterResource(Res.drawable.chevron_back),
        contentDescription = null,
        colorFilter = ColorFilter.tint(colorPalette.text),
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onBack)
            .padding(8.dp)
    )
}
