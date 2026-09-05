package app.vigroove.android.ui.components.themed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.vigroove.android.utils.semiBold
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.NavigationEndpoint

/**
 * Pinta la lista de artistas de Innertube dejando **clicable cada uno por separado**.
 *
 * Hay un detalle de Innertube que hay que tener presente para entender el código: `authors` no es una lista
 * de artistas, es la lista de *runs* del texto, y **los separadores van dentro como elementos propios**
 * (`splitBySeparator` parte por " • " pero deja las comas). Por eso se pinta run a run uniéndolos sin nada
 * en medio: el ", " ya viene puesto. Los runs que traen `endpoint` son los artistas de verdad y se hacen
 * clicables; los demás son el pegamento y se pintan como texto normal.
 */
// La lista de `authors` viene tal cual de Innertube y se pinta y se tira; no merece envolverla en un tipo
// inmutable solo para callar al compilador de Compose (esto no está en un bucle de recomposición caliente).
@Suppress("UnstableCollections")
@Composable
fun ClickableArtists(
    authors: List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(modifier = modifier) {
        authors.forEach { author ->
            val name = author.name.orEmpty()
            if (name.isEmpty()) return@forEach
            val browseId = author.endpoint?.browseId

            BasicText(
                text = name,
                style = typography.xs.semiBold.copy(
                    color = if (browseId == null) colorPalette.textSecondary else colorPalette.text
                ),
                maxLines = 1,
                modifier = if (browseId == null) Modifier
                else Modifier.clickable { onArtistClick(browseId) }
            )
        }
    }
}
