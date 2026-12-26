package app.vigroove.android.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class BrowserTest {
    @Test
    fun `drops the bundled library path when the host had none`() {
        val env = mutableMapOf(
            "VIGROOVE_HOST_LD_LIBRARY_PATH" to "",
            "LD_LIBRARY_PATH" to "/tmp/.mount_x/usr/lib",
            "VLC_PLUGIN_PATH" to "/tmp/.mount_x/usr/lib/vlc/plugins",
            "HOME" to "/home/u"
        )
        restoreHostEnvironment(env)
        assertEquals(mapOf("HOME" to "/home/u"), env.toMap())
    }

    @Test
    fun `gives back the library path the host had`() {
        val env = mutableMapOf(
            "VIGROOVE_HOST_LD_LIBRARY_PATH" to "/opt/lib",
            "LD_LIBRARY_PATH" to "/tmp/.mount_x/usr/lib:/opt/lib"
        )
        restoreHostEnvironment(env)
        assertEquals(mapOf("LD_LIBRARY_PATH" to "/opt/lib"), env.toMap())
    }

    @Test
    fun `leaves the environment alone outside the AppImage`() {
        val env = mutableMapOf("LD_LIBRARY_PATH" to "/opt/lib", "VLC_PLUGIN_PATH" to "/opt/vlc")
        restoreHostEnvironment(env)
        assertEquals(mapOf("LD_LIBRARY_PATH" to "/opt/lib", "VLC_PLUGIN_PATH" to "/opt/vlc"), env.toMap())
    }
}
