package app.vigroove.android.ui.components.themed

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vigroove.android.utils.align
import app.vigroove.android.utils.disabled
import app.vigroove.android.utils.secondary
import app.vigroove.android.utils.semiBold
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.from_wikipedia
import app.vigroove.composeapp.generated.resources.quote_close
import app.vigroove.composeapp.generated.resources.quote_open
import app.vigroove.composeapp.generated.resources.wikipedia_cc_by_sa
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.providers.innertube.Innertube
import org.jetbrains.compose.resources.stringResource

/** Info bajo la cabecera de álbum/playlist: nº de pistas/duración, año y descripción (como en ViTune). */
@Composable
fun PlaylistInfo(
    description: String?,
    year: String?,
    otherInfo: String?,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 8.dp)
    ) {
        otherInfo?.let { info ->
            BasicText(
                text = info,
                style = typography.s.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
        }
        year?.let { year ->
            BasicText(
                text = year,
                style = typography.s.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
        }
        description?.let { description ->
            Attribution(text = description)
        }
    }
}

@Composable
fun PlaylistInfo(
    playlist: Innertube.PlaylistOrAlbumPage?,
    modifier: Modifier = Modifier
) = PlaylistInfo(
    description = playlist?.description,
    year = playlist?.year,
    otherInfo = playlist?.otherInfo,
    modifier = modifier
)

/**
 * Descripción expandible con comillas tipográficas grandes (portado del `Attribution` de ViTune).
 * Se usa para la descripción de álbum/playlist y también de artista.
 */
@Composable
fun Attribution(
    text: String,
    modifier: Modifier = Modifier
) = Column {
    val (_, typography) = LocalAppearance.current

    val attributionsIndex = text.lastIndexOf("\n\n${stringResource(Res.string.from_wikipedia)}")

    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflow by rememberSaveable { mutableStateOf(false) }

    AnimatedContent(
        targetState = expanded,
        label = ""
    ) { isExpanded ->
        Row(
            modifier = modifier.let {
                if (overflow) it.clickable { expanded = !expanded } else it
            }
        ) {
            BasicText(
                text = stringResource(Res.string.quote_open),
                style = typography.xxl.semiBold,
                modifier = Modifier
                    .offset(y = (-8).dp)
                    .align(Alignment.Top)
            )
            BasicText(
                text = if (attributionsIndex == -1) text else text.substring(0, attributionsIndex),
                style = typography.xxs.secondary,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .weight(1f),
                maxLines = if (isExpanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = {
                    if (!expanded) overflow = it.hasVisualOverflow
                }
            )
            BasicText(
                text = stringResource(Res.string.quote_close),
                style = typography.xxl.semiBold,
                modifier = Modifier
                    .offset(y = 4.dp)
                    .align(Alignment.Bottom)
            )
        }
    }

    if (attributionsIndex != -1) BasicText(
        text = stringResource(Res.string.wikipedia_cc_by_sa),
        style = typography.xxs.disabled.align(TextAlign.End),
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp)
    )
}
