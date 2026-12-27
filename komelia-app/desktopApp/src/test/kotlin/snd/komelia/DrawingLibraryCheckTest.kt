// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class DrawingLibraryCheckTest {

    @Test
    fun `a missing libGL names what to install`() {
        val failure = RuntimeException(
            "Failed to load library /x/libskiko-linux-x64.so",
            UnsatisfiedLinkError("libGL.so.1: cannot open shared object file: No such file or directory"),
        )
        val message = DrawingLibraryCheck.plainMessage(failure)
        assertContains(message, "OpenGL library (libGL)")
        assertContains(message, "libgl1")
        assertContains(message, "mesa-libGL")
        assertFalse(message.contains("UnsatisfiedLinkError"))
    }

    @Test
    fun `another failure still says it in plain words`() {
        val message = DrawingLibraryCheck.plainMessage(UnsatisfiedLinkError("libfontconfig.so.1: cannot open"))
        assertContains(message, "can't start")
        assertContains(message, "Details says what was missing")
        assertFalse(message.contains("libfontconfig"))
    }

    @Test
    fun `a failure without any message is handled`() {
        assertContains(DrawingLibraryCheck.plainMessage(RuntimeException()), "can't start")
    }
}
