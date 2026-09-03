package app.vigroove.android.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import app.vigroove.desktop.tracksTextFocus
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vigroove.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vigroove.android.ui.components.themed.Header
import app.vigroove.android.ui.components.themed.SecondaryTextButton
import app.vigroove.android.ui.screens.searchresult.SearchResultScreen
import app.vigroove.android.utils.align
import app.vigroove.android.utils.disabled
import app.vigroove.android.utils.medium
import app.vigroove.android.utils.secondary
import app.vigroove.composeapp.generated.resources.Res
import app.vigroove.composeapp.generated.resources.arrow_forward
import app.vigroove.composeapp.generated.resources.clear
import app.vigroove.composeapp.generated.resources.close
import app.vigroove.composeapp.generated.resources.search
import app.vigroove.composeapp.generated.resources.search_placeholder
import app.vigroove.composeapp.generated.resources.time
import app.vigroove.composeapp.generated.resources.view_album
import app.vigroove.composeapp.generated.resources.view_playlist
import app.vigroove.core.database.models.SearchQuery
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.desktop.data.Database
import app.vigroove.desktop.data.UIStatePreferences
import app.vigroove.providers.innertube.Innertube
import app.vigroove.providers.innertube.models.bodies.BrowseBody
import app.vigroove.providers.innertube.models.bodies.SearchSuggestionsBody
import app.vigroove.providers.innertube.requests.playlistPage
import app.vigroove.providers.innertube.requests.searchSuggestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.net.URI
import app.vigroove.android.ui.components.LocalMenuState
import app.vigroove.android.ui.components.themed.HomeTab
import app.vigroove.android.ui.components.themed.MediaItemMenu
import app.vigroove.android.ui.components.themed.NavigationRailDesktop
import app.vigroove.android.ui.items.SongItem
import app.vigroove.composeapp.generated.resources.chevron_back
import app.vigroove.composeapp.generated.resources.globe
import app.vigroove.composeapp.generated.resources.library
import app.vigroove.composeapp.generated.resources.online
import app.vigroove.core.database.models.Song
import app.vigroove.core.ui.Dimensions
import app.vigroove.player.LocalPlayerController
import app.vigroove.player.PlayableItem
import app.vigroove.player.playingSong

/** Las dos pestañas del `SearchScreen` del original: Online (historial + sugerencias) y Library (local). */
private val SEARCH_ENTRY_TABS: List<HomeTab>
    @Composable get() = listOf(
        HomeTab(Res.string.online, Res.drawable.globe),
        HomeTab(Res.string.library, Res.drawable.library)
    )

/**
 * Búsqueda (port fiel de ViTune): `Header` con `BasicTextField`, historial (Room) y sugerencias
 * (innertube). Al enviar, muestra los resultados con 5 pestañas.
 *
 * Dos pestañas, como el original: **Online** y **Library** (busca en tu biblioteca por título/artista).
 * El texto escrito se comparte entre ambas, así que puedes cambiar de pestaña sin reescribir la consulta.
 */
@Composable
fun SearchScreenDesktop(
    initialQuery: String,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(0) }
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(initialQuery, TextRange(initialQuery.length)))
    }
    var submittedQuery by remember { mutableStateOf(if (initialQuery.isNotBlank()) initialQuery else null) }

    var history by remember { mutableStateOf<List<SearchQuery>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(textFieldValue.text) {
        Database.queries("%${textFieldValue.text}%").collect { history = it }
    }
    LaunchedEffect(textFieldValue.text) {
        if (textFieldValue.text.isEmpty()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(500)
        suggestions = Innertube.searchSuggestions(SearchSuggestionsBody(input = textFieldValue.text))
            ?.getOrNull().orEmpty()
    }

    // Detección de URL de playlist/álbum de YouTube (port de OnlineSearch.kt).
    val playlistId = remember(textFieldValue.text) {
        runCatching {
            val uri = URI(textFieldValue.text)
            uri.takeIf {
                (it.host?.endsWith("youtube.com", ignoreCase = true) == true) &&
                    it.path?.trimEnd('/')?.substringAfterLast('/')
                        ?.equals("playlist", ignoreCase = true) == true
            }?.query
                ?.split("&")
                ?.firstNotNullOfOrNull { param ->
                    val parts = param.split("=", limit = 2)
                    if (parts.getOrNull(0) == "list") parts.getOrNull(1) else null
                }
        }.getOrNull()
    }

    val focusRequester = remember { FocusRequester() }
    val lazyListState = rememberLazyListState()

    fun submit(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        Database.insert(SearchQuery(query = q))
        submittedQuery = q
    }

    submittedQuery?.let { query ->
        SearchResultScreen(
            query = query,
            onSearchAgain = { submittedQuery = null },
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onPlaylistClick = onPlaylistClick,
            tabIndex = UIStatePreferences.searchResultsTabIndex,
            onTabIndexChange = {
                UIStatePreferences.searchResultsTabIndex = it
                // Al cambiar de pestaña, borra la búsqueda: vuelve al input vacío de esa categoría.
                submittedQuery = null
                textFieldValue = TextFieldValue("")
            }
        )
        return
    }

    LaunchedEffect(Unit) {
        delay(300)
        focusRequester.requestFocus()
    }

    Row(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        // El rail hace de "volver" (flecha arriba) y de selector Online/Library, como el Scaffold del original.
        NavigationRailDesktop(
            topIcon = Res.drawable.chevron_back,
            onTopIconClick = onBack,
            tabIndex = tab,
            onTabIndexChange = { tab = it },
            tabs = SEARCH_ENTRY_TABS
        )

        if (tab == 1) {
            LocalSongSearch(
                textFieldValue = textFieldValue,
                onTextFieldValueChange = { textFieldValue = it },
                focusRequester = focusRequester,
                modifier = Modifier.fillMaxSize()
            )
            return@Row
        }

        Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(
                titleContent = {
                    SearchTextField(
                        textFieldValue = textFieldValue,
                        onValueChange = { textFieldValue = it },
                        focusRequester = focusRequester,
                        onSubmit = { submit(it) }
                    )
                },
                actionsContent = {
                    playlistId?.let { id ->
                        val isAlbum = id.startsWith("OLAK5uy_")
                        SecondaryTextButton(
                            text = if (isAlbum) stringResource(Res.string.view_album)
                            else stringResource(Res.string.view_playlist),
                            onClick = {
                                val browseId = "VL$id"
                                if (isAlbum) scope.launch {
                                    val albumBrowseId = withContext(Dispatchers.IO) {
                                        Innertube.playlistPage(BrowseBody(browseId = browseId))
                                            ?.getOrNull()?.songsPage?.items?.firstOrNull()
                                            ?.album?.endpoint?.browseId
                                    }
                                    albumBrowseId?.let(onAlbumClick)
                                } else onPlaylistClick(browseId)
                            }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (textFieldValue.text.isNotEmpty()) SecondaryTextButton(
                        text = stringResource(Res.string.clear),
                        onClick = { textFieldValue = TextFieldValue() }
                    )
                }
            )

            LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
                items(items = history, key = { it.id }) { sq ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { submit(sq.query) }.fillMaxWidth().padding(all = 16.dp).animateItem()
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.time),
                            contentDescription = null,
                            colorFilter = ColorFilter.disabled,
                            modifier = Modifier.padding(horizontal = 8.dp).size(20.dp)
                        )
                        BasicText(text = sq.query, style = typography.s.secondary, modifier = Modifier.padding(horizontal = 8.dp).weight(1f))
                        Image(
                            painter = painterResource(Res.drawable.close),
                            contentDescription = null,
                            colorFilter = ColorFilter.disabled,
                            modifier = Modifier
                                .clickable(
                                    indication = ripple(bounded = false),
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = { Database.delete(sq) }
                                )
                                .padding(horizontal = 8.dp).size(20.dp)
                        )
                        Image(
                            painter = painterResource(Res.drawable.arrow_forward),
                            contentDescription = null,
                            colorFilter = ColorFilter.disabled,
                            modifier = Modifier
                                .clickable(
                                    indication = ripple(bounded = false),
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = { textFieldValue = TextFieldValue(sq.query, TextRange(sq.query.length)) }
                                )
                                .rotate(225f).padding(horizontal = 8.dp).size(22.dp)
                        )
                    }
                }

                items(items = suggestions) { suggestion ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { submit(suggestion) }.fillMaxWidth().padding(all = 16.dp)
                    ) {
                        Image(
                            painter = painterResource(Res.drawable.search),
                            contentDescription = null,
                            colorFilter = ColorFilter.disabled,
                            modifier = Modifier.padding(horizontal = 8.dp).size(20.dp)
                        )
                        BasicText(text = suggestion, style = typography.s.secondary, modifier = Modifier.padding(horizontal = 8.dp).weight(1f))
                        Image(
                            painter = painterResource(Res.drawable.arrow_forward),
                            contentDescription = null,
                            colorFilter = ColorFilter.disabled,
                            modifier = Modifier
                                .clickable(
                                    indication = ripple(bounded = false),
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = { textFieldValue = TextFieldValue(suggestion, TextRange(suggestion.length)) }
                                )
                                .rotate(225f).padding(horizontal = 8.dp).size(22.dp)
                        )
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
        }
    }
}

/**
 * Pestaña "Library": busca por título/artista en lo que ya tienes (Room), sin red. Port de
 * `LocalSongSearch` del original. Clic reproduce e inicia radio a partir del tema; clic derecho, su menú.
 *
 * Como en el original, hacen falta **más de 1 carácter** para buscar: con uno solo el `LIKE '%a%'`
 * devuelve prácticamente la biblioteca entera y no ayuda a nadie.
 */
@Composable
private fun LocalSongSearch(
    textFieldValue: TextFieldValue,
    onTextFieldValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    val controller = LocalPlayerController.current
    val menuState = LocalMenuState.current
    val (currentId, playing) = playingSong()

    var items by remember { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(textFieldValue.text) {
        if (textFieldValue.text.length > 1) {
            Database.search("%${textFieldValue.text}%").collect { items = it }
        } else items = emptyList()
    }

    val lazyListState = rememberLazyListState()

    Box(modifier = modifier.background(colorPalette.background0)) {
        LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
            item(key = "header") {
                Header(
                    titleContent = {
                        SearchTextField(
                            textFieldValue = textFieldValue,
                            onValueChange = onTextFieldValueChange,
                            focusRequester = focusRequester,
                            onSubmit = {}
                        )
                    },
                    actionsContent = {
                        Spacer(Modifier.weight(1f))
                        if (textFieldValue.text.isNotEmpty()) SecondaryTextButton(
                            text = stringResource(Res.string.clear),
                            onClick = { onTextFieldValueChange(TextFieldValue()) }
                        )
                    }
                )
            }

            items(items = items, key = Song::id) { song ->
                val playable = remember(song.id) { song.toPlayable() }
                SongItem(
                    thumbnailUrl = song.thumbnailUrl,
                    title = song.title,
                    authors = song.artistsText,
                    duration = song.durationText,
                    explicit = song.explicit,
                    thumbnailSize = Dimensions.thumbnails.song,
                    isPlaying = playing && currentId == song.id,
                    onRightClick = { menuState.display { MediaItemMenu(playable, menuState::hide) } },
                    modifier = Modifier.clickable { controller?.startRadio(playable) }.animateItem()
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}

private fun Song.toPlayable() = PlayableItem(
    id = id, title = title, artist = artistsText,
    artworkUrl = thumbnailUrl, durationText = durationText, explicit = explicit
)

/**
 * Campo de texto de búsqueda con placeholder animado (fadeIn/fadeOut). Extraído a su propia función
 * para que el `AnimatedVisibility` resuelva el overload sin `Box`/`Column` scope (solo `BoxScope`).
 */
@Composable
private fun SearchTextField(
    textFieldValue: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    onSubmit: (String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    Box {
        AnimatedVisibility(
            visible = textFieldValue.text.isEmpty(),
            enter = fadeIn(tween(durationMillis = 300)),
            exit = fadeOut(tween(durationMillis = 300)),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            BasicText(
                text = stringResource(Res.string.search_placeholder),
                maxLines = 1,
                style = typography.xxl.secondary
            )
        }
        BasicTextField(
            value = textFieldValue,
            onValueChange = onValueChange,
            textStyle = typography.xxl.medium.align(TextAlign.End),
            singleLine = true,
            maxLines = 1,
            cursorBrush = SolidColor(colorPalette.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (textFieldValue.text.isNotEmpty()) onSubmit(textFieldValue.text) }),
            visualTransformation = TrailingSpacesVisible,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).tracksTextFocus()
        )
    }
}

/**
 * Pinta los espacios FINALES como espacio duro (U+00A0), sin tocar el valor real del campo.
 *
 * El campo va alineado a la derecha (`TextAlign.End`, del diseño del original) y los motores de texto
 * **descartan los espacios finales al medir la línea** para alinearla. Resultado: escribías "Bob␣" y el
 * espacio no ocupaba ancho, el cursor no se movía y parecía que la tecla no había entrado — hasta que
 * escribías la letra siguiente y el espacio dejaba de ser final.
 *
 * El espacio duro **no se descarta** (no es una oportunidad de corte de línea), así que sí se mide y el
 * cursor avanza. Solo se cambian los del final: los de en medio ya se ven bien y no hay motivo para tocarlos.
 *
 * `OffsetMapping.Identity` es correcto porque la sustitución es **1 carácter por 1 carácter**: las posiciones
 * del cursor y de la selección siguen coincidiendo con el texto real.
 *
 * El bug viene **de ViTune**: su `LocalSongSearch.kt` tiene el mismo `align(TextAlign.End)`.
 */
/** Espacio duro (U+00A0). **Escapado a propósito**: escrito literal es invisible al leer el código. */
private const val NBSP = "\u00A0"

private val TrailingSpacesVisible = VisualTransformation { text ->
    val raw = text.text
    val trimmed = raw.trimEnd(' ')
    if (trimmed.length == raw.length) TransformedText(text, OffsetMapping.Identity)
    else TransformedText(
        AnnotatedString(trimmed + NBSP.repeat(raw.length - trimmed.length)),
        OffsetMapping.Identity
    )
}
