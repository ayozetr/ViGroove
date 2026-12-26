package app.vigroove.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.vigroove.android.ui.components.BottomSheetMenu
import app.vigroove.android.ui.screens.album.AlbumScreenDesktop
import app.vigroove.android.ui.screens.artist.ArtistScreenDesktop
import app.vigroove.android.ui.screens.mood.MoodScreenDesktop
import app.vigroove.android.ui.screens.mood.MoreAlbumsScreenDesktop
import app.vigroove.android.ui.screens.mood.MoreMoodsScreenDesktop
import app.vigroove.android.ui.screens.playlist.BuiltInPlaylistScreenDesktop
import app.vigroove.android.ui.screens.playlist.LocalPlaylistScreenDesktop
import app.vigroove.android.ui.screens.playlist.PlaylistScreenDesktop
import app.vigroove.android.ui.screens.search.SearchScreenDesktop
import app.vigroove.core.ui.LocalAppearance
import app.vigroove.player.FullPlayer
import app.vigroove.player.MiniPlayer
import app.vigroove.providers.innertube.Innertube

/**
 * Navegación de escritorio: pila de destinos sencilla y fiable (back con ESC/botón).
 * Nota: el módulo `compose:routing` (RouteHandler/Route DSL con context-receivers) queda pendiente de
 * cablear como navegación "oficial"; esta pila la sustituye de momento para mantener la build en verde.
 */
sealed interface Destination {
    data object Home : Destination
    data class Album(val browseId: String) : Destination
    data class Artist(val browseId: String) : Destination
    data class Playlist(val browseId: String) : Destination
    data class LocalPlaylist(val id: Long) : Destination
    data class BuiltInPlaylist(val playlist: app.vigroove.core.data.enums.BuiltInPlaylist) : Destination
    data class Search(val initialQuery: String = "") : Destination
    data object Settings : Destination

    /**
     * Discover. Se lleva el [Innertube.Mood.Item] entero en vez de un id: el mood se identifica por
     * `browseId` + `params` juntos, y el original hace lo mismo (su `Mood` de UI es Parcelable, que en
     * escritorio no aplica ni hace falta — `Mood.Item` ya es una data class corriente).
     */
    data class Mood(val mood: Innertube.Mood.Item) : Destination
    data object MoreMoods : Destination
    data object MoreAlbums : Destination
}

class Navigator {
    val stack = mutableStateListOf<Destination>(Destination.Home)
    val current: Destination get() = stack.last()
    val canPop: Boolean get() = stack.size > 1

    /**
     * Abre [destination]. El reproductor ampliado se recoge porque TAPA la pantalla: sin esto, "Ir al álbum"
     * o Ctrl+F desde él navegaban por detrás y parecía que no hacían nada.
     */
    fun push(destination: Destination) {
        playerExpanded = false
        if (destination != current) stack.add(destination)
    }

    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    /** Player a pantalla completa como overlay (se expande desde el mini-player). */
    var playerExpanded by mutableStateOf(false)
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No Navigator provided") }

@Composable
fun AppRoot(navigator: Navigator) {
    val colorPalette = LocalAppearance.current.colorPalette
    Box(modifier = Modifier.fillMaxSize().background(colorPalette.background0)) {
        // El mini-player RESERVA su espacio (no superpone): la pantalla vive en un peso 1f encima de él,
        // así el FAB/buscador nunca queda tapado. El mini-player ocupa 0 alto cuando no hay tema sonando.
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val dest = navigator.current
                // `key`: dos álbumes seguidos son la misma llamada para Compose, y el segundo heredaba el
                // estado del primero (sus temas, el scroll, el filtro).
                key(dest) {
                    when (dest) {
                        Destination.Home -> app.vigroove.android.ui.screens.home.HomeScreenDesktop()

                        is Destination.Album -> AlbumScreenDesktop(
                            browseId = dest.browseId,
                            onBack = navigator::pop,
                            onAlbumClick = { navigator.push(Destination.Album(it)) },
                            onArtistClick = { navigator.push(Destination.Artist(it)) }
                        )

                        is Destination.Artist -> ArtistScreenDesktop(
                            browseId = dest.browseId,
                            onBack = navigator::pop,
                            onAlbumClick = { navigator.push(Destination.Album(it)) }
                        )

                        is Destination.Playlist -> PlaylistScreenDesktop(
                            browseId = dest.browseId,
                            onBack = navigator::pop
                        )

                        is Destination.LocalPlaylist -> LocalPlaylistScreenDesktop(
                            playlistId = dest.id,
                            onBack = navigator::pop,
                            onDelete = navigator::pop
                        )

                        is Destination.BuiltInPlaylist -> BuiltInPlaylistScreenDesktop(
                            playlist = dest.playlist,
                            onBack = navigator::pop
                        )

                        is Destination.Search -> SearchScreenDesktop(
                            initialQuery = dest.initialQuery,
                            onBack = navigator::pop,
                            onAlbumClick = { navigator.push(Destination.Album(it)) },
                            onArtistClick = { navigator.push(Destination.Artist(it)) },
                            onPlaylistClick = { navigator.push(Destination.Playlist(it)) }
                        )

                        Destination.Settings ->
                            app.vigroove.android.ui.screens.settings.SettingsScreenDesktop(onBack = navigator::pop)

                        is Destination.Mood -> MoodScreenDesktop(
                            mood = dest.mood,
                            onBack = navigator::pop,
                            onAlbumClick = { navigator.push(Destination.Album(it)) },
                            onArtistClick = { navigator.push(Destination.Artist(it)) },
                            onPlaylistClick = { navigator.push(Destination.Playlist(it)) }
                        )

                        Destination.MoreMoods -> MoreMoodsScreenDesktop(
                            onBack = navigator::pop,
                            onMoodClick = { navigator.push(Destination.Mood(it)) }
                        )

                        Destination.MoreAlbums -> MoreAlbumsScreenDesktop(
                            onBack = navigator::pop,
                            onAlbumClick = { navigator.push(Destination.Album(it)) }
                        )
                    }
                }
            }

            MiniPlayer(onExpand = { navigator.playerExpanded = true })
        }

        if (navigator.playerExpanded) {
            FullPlayer(onCollapse = { navigator.playerExpanded = false })
        }

        // Overlay de menús contextuales (long-press / clic derecho); se muestra sobre todo lo demás.
        BottomSheetMenu(modifier = Modifier.align(Alignment.BottomCenter))
    }
}
