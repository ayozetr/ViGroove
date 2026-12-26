package app.vigroove.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Dimensions {
    object Thumbnails {
        val album = 108.dp
        val artist = 92.dp
        val song = 54.dp
        val playlist = album

        val player = Player

        object Player {
            val song
                @Composable get() = with(LocalDensity.current) {
                    val size = LocalWindowInfo.current.containerSize
                    minOf(size.width, size.height).toDp()
                }
        }
    }

    val thumbnails = Thumbnails

    object Items {
        val moodHeight = 64.dp
        val headerHeight = 140.dp
        val collapsedPlayerHeight = 64.dp

        val verticalPadding = 8.dp
        val horizontalPadding = 8.dp
        val alternativePadding = 12.dp

        val gap = 4.dp

        /** Lo que mide una canción en una lista: lo que mande entre la miniatura y sus dos líneas de texto. */
        val songHeight
            @Composable get() = with(LocalDensity.current) {
                maxOf(Thumbnails.song, songLineHeight.toDp() * 2 + gap) + verticalPadding * 2
            }

        private val songLineHeight = 21.sp
    }

    val items = Items

    object NavigationRail {
        val width = 60.dp
        val widthLandscape = 120.dp
        val iconOffset = 6.dp
    }

    val navigationRail = NavigationRail
}
