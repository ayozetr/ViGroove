package app.vigroove.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RunningAppImageTest {
    private val appImage = File.createTempFile("ViGroove", ".AppImage").also { it.deleteOnExit() }

    @Test
    fun `is the AppImage whose JVM is running`() {
        assertEquals(
            appImage,
            runningAppImage(appImage.path, "/tmp/.mount_ViGrooAbc", "/tmp/.mount_ViGrooAbc/lib/runtime")
        )
    }

    @Test
    fun `is not the AppImage of the program that launched it`() {
        assertNull(runningAppImage(appImage.path, "/tmp/.mount_TermAbc", "/usr/lib/jvm/java-26-openjdk"))
        assertNull(runningAppImage(appImage.path, "/tmp/.mount_Vi", "/tmp/.mount_ViGrooAbc/lib/runtime"))
    }

    @Test
    fun `is nothing outside an AppImage`() {
        assertNull(runningAppImage(null, null, "/usr/lib/jvm/java-26-openjdk"))
        assertNull(runningAppImage("/no/existe.AppImage", "/tmp/.mount_x", "/tmp/.mount_x/lib/runtime"))
    }
}
