package app.vigroove.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortcutGroupTest {
    @Test
    fun `AltGr llega como Ctrl mas Alt y no es un atajo`() {
        assertNull(shortcutGroup(ctrl = true, alt = true, meta = false))
    }

    @Test
    fun `Alt y Meta son del escritorio`() {
        assertNull(shortcutGroup(ctrl = false, alt = true, meta = false))
        assertNull(shortcutGroup(ctrl = false, alt = false, meta = true))
    }

    @Test
    fun `Ctrl y las teclas sueltas van a tablas distintas`() {
        assertEquals(ShortcutGroup.Ctrl, shortcutGroup(ctrl = true, alt = false, meta = false))
        assertEquals(ShortcutGroup.Plain, shortcutGroup(ctrl = false, alt = false, meta = false))
    }
}
