// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals

/** Makes [link] lead to the folder [to]: on Windows a junction, which needs no special rights there. */
fun linkFolder(link: File, to: File) {
    if (!System.getProperty("os.name").startsWith("Windows")) {
        Files.createSymbolicLink(link.toPath(), to.toPath())
        return
    }
    val made = ProcessBuilder("cmd", "/c", "mklink", "/J", link.path, to.path).redirectErrorStream(true).start()
    val said = made.inputStream.bufferedReader().readText()
    assertEquals(0, made.waitFor(), "couldn't make a link: $said")
}
