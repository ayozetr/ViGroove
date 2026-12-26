package app.vigroove.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class NavigatorTest {
    @Test
    fun `navegar recoge el reproductor ampliado`() {
        val navigator = Navigator()
        navigator.playerExpanded = true
        navigator.push(Destination.Album("a"))
        assertFalse(navigator.playerExpanded)
        assertEquals(Destination.Album("a"), navigator.current)
    }

    @Test
    fun `volver a pedir la pantalla actual no la apila otra vez`() {
        val navigator = Navigator()
        navigator.push(Destination.Search())
        navigator.playerExpanded = true
        navigator.push(Destination.Search())
        assertFalse(navigator.playerExpanded)
        navigator.pop()
        assertEquals(Destination.Home, navigator.current)
    }
}
