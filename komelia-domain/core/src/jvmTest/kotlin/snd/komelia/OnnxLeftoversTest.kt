// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.io.File
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnnxLeftoversTest {
    private val temp = createTempDirectory("onnx-leftovers").toFile()
    private val onnx = File(temp, "onnx")
    private val outside = File(temp, "outside")

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    private fun file(folder: File, name: String) = File(folder, name).apply {
        parentFile.mkdirs()
        writeText("something")
    }

    @Test
    fun theFoldersGoWithEverythingInThemAndNothingElseDoes() {
        file(onnx, "panels/rf-detr-med.onnx")
        file(onnx, "mangajanai/2x.onnx")
        file(onnx, "notes.txt")
        val runtime = file(temp, "onnxruntime/data/runtime.dll")
        val other = listOf("komelia.sqlite", "offline_libraries/Komga/Book.cbz", "onnx2/a.onnx").map { file(temp, it) }

        OnnxLeftovers.delete(listOf(onnx, File(temp, "onnxruntime"), File(temp, "never-there")))

        assertFalse(onnx.exists())
        assertFalse(runtime.parentFile.parentFile.exists())
        assertTrue(other.all { it.exists() })
    }

    @Test
    fun aFolderWithABookInItStaysWhole() {
        val kept = listOf(file(onnx, "panels/rf-detr-med.onnx"), file(onnx, "deep/down/Book 1.CBZ"))
        val runtime = file(temp, "onnxruntime/runtime.dll")

        OnnxLeftovers.delete(listOf(onnx, File(temp, "onnxruntime")))

        assertTrue(kept.all { it.exists() })
        assertFalse(runtime.exists(), "the others go all the same")
    }

    @Test
    fun whatALinkLeadsToIsNeverTouched() {
        val books = listOf(file(outside, "Book 1.cbz"), file(outside, "model.onnx"))
        file(onnx, "a.onnx")
        assertTrue(link(File(onnx, "elsewhere"), outside))

        OnnxLeftovers.delete(listOf(onnx))

        assertFalse(onnx.exists())
        assertTrue(books.all { it.exists() })
    }

    @Test
    fun aFolderThatIsItselfALinkStays() {
        val books = listOf(file(outside, "Book 1.cbz"), file(outside, "model.onnx"))
        assertTrue(link(onnx, outside))

        OnnxLeftovers.delete(listOf(onnx))

        assertTrue(books.all { it.exists() })
        assertEquals(2, onnx.list()?.size)
    }

    @Test
    fun aFileInTheWayIsLeftAlone() {
        onnx.writeText("not a folder")
        OnnxLeftovers.delete(listOf(onnx))
        assertTrue(onnx.exists())
    }

    /** On Windows a junction, which needs no special rights, and is the harder case. */
    private fun link(at: File, to: File): Boolean {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            Files.createSymbolicLink(at.toPath(), to.toPath())
            return true
        }
        val made = ProcessBuilder("cmd", "/c", "mklink", "/J", at.path, to.path).redirectErrorStream(true).start()
        made.inputStream.readBytes()
        return made.waitFor() == 0
    }
}
