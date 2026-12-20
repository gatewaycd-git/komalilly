// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalBookKind
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** fork (20 Dec): a file the computer's file manager asks to have opened. */
class DesktopIncomingFilesTest {
    private val folder = createTempDirectory("komalilly-open-with")

    @AfterTest
    fun cleanUp() {
        folder.toFile().deleteRecursively()
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun file(name: String, bytes: ByteArray): Path = folder.resolve(name).also { it.writeBytes(bytes) }
    private fun read(path: Path) = runBlocking { DesktopIncomingFiles.read(path.toString()) }
    private fun trouble(path: String) =
        assertFailsWith<IncomingFileException> { runBlocking { DesktopIncomingFiles.read(path) } }.trouble

    @Test
    fun aComicIsReadWhereItIs() {
        val comic = file("Alpha 01.cbz", zip("01.jpg" to "x"))
        val incoming = read(comic)
        assertEquals(LocalBookKind.ZIP, incoming.kind)
        assertEquals(comic.toAbsolutePath().normalize().toString(), incoming.file.key)
        assertEquals("Alpha 01.cbz", incoming.file.name)
        assertEquals(Files.size(comic), incoming.file.size)
    }

    @Test
    fun anEpubIsAnEpub() {
        val book = file("Novel.epub", zip("mimetype" to "application/epub+zip", "content.opf" to "<package/>"))
        assertEquals(LocalBookKind.EPUB, read(book).kind)
    }

    @Test
    fun aComicWithoutItsEndingKeepsItsName() {
        val comic = file("Alpha 01", zip("01.jpg" to "x"))
        val incoming = read(comic)
        assertEquals(LocalBookKind.ZIP, incoming.kind)
        assertEquals("Alpha 01.zip", incoming.file.name)
    }

    @Test
    fun theSameFileMovedOrRenamedIsTheSameBook() {
        val bytes = zip("01.jpg" to "x", "02.jpg" to "y")
        val first = read(file("Alpha 01.cbz", bytes))
        Files.createDirectories(folder.resolve("moved"))
        val moved = read(file("moved/Renamed.cbz", bytes))
        assertEquals(first.fingerprint, moved.fingerprint)
        assertNotEquals(first.fingerprint, read(file("Other.cbz", zip("01.jpg" to "z"))).fingerprint)
    }

    @Test
    fun whatIsNoBookIsSaidSo() {
        assertEquals(IncomingTrouble.NOT_A_BOOK, trouble(file("notes.txt", "just words".toByteArray()).toString()))
        assertEquals(IncomingTrouble.NOT_A_BOOK, trouble(folder.toString()))
    }

    @Test
    fun aFileThatIsGoneIsSaidSo() {
        assertEquals(IncomingTrouble.GONE, trouble(folder.resolve("gone.cbz").toString()))
        assertEquals(IncomingTrouble.GONE, trouble("\u0000"))
    }

    @Test
    fun theFileIsOnlyRead() {
        val comic = file("Alpha 01.cbz", zip("01.jpg" to "x"))
        val before = Files.readAllBytes(comic) to Files.getLastModifiedTime(comic)
        read(comic)
        assertTrue(Files.readAllBytes(comic).contentEquals(before.first))
        assertEquals(before.second, Files.getLastModifiedTime(comic))
    }
}
