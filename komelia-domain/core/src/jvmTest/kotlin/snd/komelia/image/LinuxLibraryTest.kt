// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Linux: the newer GLib and libstdc++, the system's or the app's own, is used (older ones: no start). */
class LinuxLibraryTest {
    private val glib = LinuxLibrary.GLIB
    private val cxx = LinuxLibrary.CXX

    @Test
    fun `the version from the file's name`() {
        assertEquals(80, glib.versionIn("libglib-2.0.so.0.8000.0"))
        assertEquals(74, glib.versionIn("libglib-2.0.so.0.7400.6"))
        assertEquals(null, glib.versionIn("libglib-2.0.so.0"))
        assertEquals(30, cxx.versionIn("libstdc++.so.6.0.30"))
        assertEquals(null, cxx.versionIn("libstdc++.so.6"))
    }

    @Test
    fun `the newer one is used`() {
        assertTrue(glib.useBundled(87))
        assertFalse(glib.useBundled(88))
        assertTrue(cxx.useBundled(30))
        assertFalse(cxx.useBundled(34))
        assertTrue(glib.useBundled(null))
    }

    @Test
    fun `the newest in the system's folders, missing folders skipped`() {
        val temp: File = createTempDirectory("libraries").toFile()
        for (name in listOf("libglib-2.0.so.0.8000.0", "libglib-2.0.so.0", "libstdc++.so.6.0.33")) {
            temp.resolve(name).writeText("")
        }
        val folders = listOf(temp.resolve("none").toPath(), temp.toPath())
        assertEquals(80, glib.systemVersion(folders))
        assertEquals(33, cxx.systemVersion(folders))
        assertEquals(null, glib.systemVersion(folders.take(1)))
        temp.deleteRecursively()
    }
}
