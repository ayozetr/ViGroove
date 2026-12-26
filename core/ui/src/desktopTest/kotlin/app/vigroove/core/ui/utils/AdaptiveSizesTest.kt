package app.vigroove.core.ui.utils

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdaptiveSizesTest {
    @Test
    fun `a phone keeps the cover as wide as the list`() =
        assertEquals(336.dp, coverSize(maxWidth = 336.dp, maxHeight = 1000.dp, window = DpSize(412.dp, 892.dp)))

    @Test
    fun `the cover leaves room for the songs on any window`() {
        // Tableta en vertical, plegable abierto y ventana ancha.
        assertTrue(coverSize(724.dp, 1280.dp, DpSize(800.dp, 1280.dp)) <= 640.dp)
        assertTrue(coverSize(705.dp, 673.dp, DpSize(841.dp, 673.dp)) <= 282.dp)
        assertTrue(coverSize(2400.dp, 1440.dp, DpSize(2560.dp, 1440.dp)) <= 960.dp)
    }

    @Test
    fun `a very short window does not ask for a negative cover`() =
        assertEquals(0.dp, coverSize(maxWidth = 500.dp, maxHeight = 120.dp, window = DpSize(600.dp, 120.dp)))

    @Test
    fun `a small square window stacks things instead of squeezing them`() {
        assertFalse(DpSize(360.dp, 360.dp).fitsSideBySide)
        assertTrue(DpSize(568.dp, 320.dp).fitsSideBySide)
        assertFalse(DpSize(800.dp, 1280.dp).fitsSideBySide)
    }

    @Test
    fun `wide windows get more columns and phones just one`() {
        assertEquals(0.75f, columnFraction(300.dp))
        assertEquals(0.475f, columnFraction(740.dp))
        assertEquals(0.95f / 7, columnFraction(2400.dp))

        assertEquals(2, columnCount(260.dp, minWidth = 200.dp, min = 2))
        assertEquals(5, columnCount(1000.dp, minWidth = 200.dp, min = 2))
    }

    @Test
    fun `dialogs give up their margin before their content`() {
        assertEquals(DpSize(48.dp, 48.dp), dialogMargins(DpSize(412.dp, 892.dp)))
        assertEquals(DpSize(48.dp, 16.dp), dialogMargins(DpSize(740.dp, 360.dp)))
        assertEquals(DpSize(24.dp, 16.dp), dialogMargins(DpSize(320.dp, 533.dp)))
    }
}
