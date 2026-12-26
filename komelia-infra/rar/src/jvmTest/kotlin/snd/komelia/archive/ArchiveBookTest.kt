// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.archive

import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each sample has three pages that say which they are; they were made with Python's py7zr and tarfile. */
class ArchiveBookTest {
    private fun sample(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/$name")) { name }.use { it.readBytes() }

    private fun book(name: String, vararg passwords: String) = bookOf(sample("archive/$name"), *passwords)
    private fun bookOf(bytes: ByteArray, vararg passwords: String) =
        archiveBook(passwords.toList()) { SeekableInMemoryByteChannel(bytes) }

    private fun page(number: Int) = "page $number ".repeat(60).encodeToByteArray()

    private fun assertOpens(book: ArchiveBook, names: List<String> = PAGES) {
        assertEquals(names.map { ArchiveBookEntry(it, 420) }, book.entries())
        // the last first: all before it have to be unpacked for that
        for (index in names.indices.reversed()) assertContentEquals(page(index + 1), book.read(names[index]))
        assertEquals(setOf(names[1]), book.readAll(setOf(names[1], "missing.jpg")).keys)
        assertContentEquals(page(3), book.readAll(names.toSet()).getValue(names[2]))
        assertNull(book.read("missing.jpg"))
        assertTrue(book.opensWith(""))
    }

    @Test
    fun `each way a 7z is packed that is known`() {
        for (name in listOf("solid", "stored", "deflate", "bzip2", "lzma1")) assertOpens(book("$name.cb7"))
    }

    @Test
    fun `each kind of TAR`() {
        for (name in listOf("plain", "oldest")) assertOpens(book("$name.cbt"))
        assertOpens(book("latin-names.cbt"), listOf("Pr\u00E9/1.jpg", "Pr\u00E8/1.jpg", "Pr\u00EA/1.jpg"))
        assertOpens(book("pax-names.cbt"), listOf("\u7B2C1\u8A71/1.jpg", "\u7B2C2\u8A71/1.jpg", "Caf\u00E9/1.jpg"))
        assertOpens(book("long-names.cbt"), (1..3).map { "x".repeat(150) + "/$it.jpg" })
    }

    @Test
    fun `with its password a protected one opens`() {
        for (name in listOf("password.cb7", "password-hidden-names.cb7")) {
            val book = book(name, "rose", "lily")
            assertEquals(PAGES, book.entries().map { it.name })
            assertContentEquals(page(3), book.read(PAGES[2]))
            assertContentEquals(page(2), book.readAll(setOf(PAGES[1])).getValue(PAGES[1]))
            // the password is known by now, but not to these
            for (other in listOf(book(name), book(name, "rose"))) {
                assertEquals(ArchiveTrouble.NEEDS_PASSWORD, troubleOf { other.entries() }, name)
                assertEquals(ArchiveTrouble.NEEDS_PASSWORD, troubleOf { other.read(PAGES[0]) }, name)
                assertEquals(ArchiveTrouble.NEEDS_PASSWORD, troubleOf { other.readAll(setOf(PAGES[0])) }, name)
            }
            assertTrue(book(name).opensWith("lily"), name)
            assertFalse(book(name).opensWith("rose"), name)
            assertFalse(book(name).opensWith(""), name)
        }
    }

    @Test
    fun `one that is packed in another way says so`() {
        for (name in listOf("archive/ppmd.cb7", "archive/zstd.cb7", "zip/really-targz.cbz", "zip/zstd.cbz"))
            assertEquals(ArchiveTrouble.OTHER_PACKING, troubleOf { bookOf(sample(name)).entries() }, name)
    }

    @Test
    fun `one that needs more memory than there is says so`() =
        assertEquals(ArchiveTrouble.NEEDS_MEMORY, troubleOf { book("big-dictionary.cb7").entries() })

    @Test
    fun `what is in it counts, not its name`() {
        for (name in listOf("zip/really-7z.cbz", "zip/really-tar.cbz", "zip/bzip2.cbz")) {
            val book = bookOf(sample(name))
            assertEquals(2, book.entries().size, name)
            assertContentEquals(page(2), book.read("002.jpg"), name)
        }
    }

    @Test
    fun `a damaged one is an error, and nothing else`() {
        val others = listOf(ByteArray(0), ByteArray(2000), "<html>404</html>".encodeToByteArray())
        for (bytes in others + sample("archive/solid.cb7").let { it.copyOf(it.size / 2) }) {
            assertIsNot<UnreadableBookFileException>(assertFailsWith<IOException> { bookOf(bytes).entries() })
        }
    }

    /** Whatever is wrong in a file, it is an [IOException]: that is what the app expects and explains. */
    @Test
    fun `any byte can be wrong`() {
        for (name in listOf("solid.cb7", "stored.cb7", "lzma1.cb7", "bzip2.cb7", "plain.cbt", "pax-names.cbt")) {
            val whole = sample("archive/$name")
            for (place in 0 until minOf(whole.size, 3000)) {
                val bytes = whole.copyOf().also { it[place] = (it[place].toInt() xor 0xFF).toByte() }
                try {
                    val book = bookOf(bytes)
                    book.readAll(book.entries().map { it.name }.toSet())
                } catch (_: IOException) {
                    continue
                }
            }
        }
    }

    private fun troubleOf(block: () -> Unit) = assertFailsWith<UnreadableBookFileException> { block() }.trouble

    private companion object {
        val PAGES = listOf("Vol/001.jpg", "Vol/002.jpg", "Vol/003.jpg")
    }
}
