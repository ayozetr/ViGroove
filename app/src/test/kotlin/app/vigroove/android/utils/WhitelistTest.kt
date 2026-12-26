package app.vigroove.android.utils

import app.vigroove.core.data.utils.Whitelist
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WhitelistTest {
    private val whitelist = Whitelist(mapOf("com.car" to setOf(Whitelist.Key(signature = "aa", release = true))))

    @Test
    fun `a listed package with another signature is rejected instead of throwing`() {
        assertTrue(whitelist.isWhitelisted("com.car", "aa"))
        assertFalse(whitelist.isWhitelisted("com.car", "bb"))
        assertFalse(whitelist.isWhitelisted("com.other", "aa"))
    }
}
