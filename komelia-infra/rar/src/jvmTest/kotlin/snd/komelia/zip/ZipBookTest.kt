// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.zip

import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each sample has two pages that say which they are; they were made with Python's zipfile, pyzipper and py7zr. */
class ZipBookTest {
    private val temp: File = createTempDirectory("komalilly-zip").toFile()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    private fun sample(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/zip/$name")) { name }.use { it.readBytes() }

    private fun book(name: String, vararg passwords: String) = bookOf(sample(name), *passwords)

    private fun bookOf(bytes: ByteArray, vararg passwords: String): ZipBook {
        val file = File.createTempFile("book", ".cbz", temp).apply { writeBytes(bytes) }
        return ZipBook(passwords.toList()) { Files.newByteChannel(file.toPath()) }
    }

    private fun page(number: Int) = "page $number ".repeat(60).encodeToByteArray()

    private fun assertOpens(book: ZipBook, first: String = "001.jpg", second: String = "002.jpg") {
        assertEquals(listOf(ZipBookEntry(first, 420), ZipBookEntry(second, 420)), book.entries())
        assertContentEquals(page(1), book.read(first))
        assertEquals(setOf(first, second), book.readAll(setOf(first, second, "missing.jpg")).keys)
        assertContentEquals(page(2), book.readAll(setOf(second)).getValue(second))
        assertNull(book.read("missing.jpg"))
    }

    @Test
    fun `each way of packing that is known`() {
        for (name in listOf("bzip2.cbz", "deflate64.cbz", "zip64.cbz")) assertOpens(book(name))
        assertOpens(book("backslashes.cbz"), "Vol/001.jpg", "Vol/002.jpg")
    }

    @Test
    fun `with its password a protected one opens`() {
        for (name in listOf("password-aes.cbz", "password-old.cbz")) {
            assertOpens(book(name, "rose", "lily"))
            // the password is known by now, but not to this one
            for (other in listOf(book(name), book(name, "rose"))) {
                assertEquals(ZipTrouble.NEEDS_PASSWORD, troubleOf { other.entries() }, name)
                assertEquals(ZipTrouble.NEEDS_PASSWORD, troubleOf { other.read("001.jpg") }, name)
            }
            assertTrue(book(name).opensWith("lily"))
            assertFalse(book(name).opensWith("rose"))
            assertFalse(book(name).opensWith(""))
        }
        assertTrue(book("bzip2.cbz").opensWith("anything"), "it has none")
    }

    @Test
    fun `one that is packed in another way says so`() {
        val others = listOf(
            "lzma.cbz", "zstd.cbz", "unknown-method.cbz", "really-7z.cbz", "really-tar.cbz", "really-targz.cbz",
        )
        for (name in others) assertEquals(ZipTrouble.OTHER_PACKING, troubleOf { book(name).entries() }, name)
        assertEquals(ZipTrouble.OTHER_PACKING, troubleOf { book("zstd.cbz").read("001.jpg") })
        assertEquals(emptyMap(), book("zstd.cbz").readAll(setOf("001.jpg")), "a cover or details are left out")
    }

    /** Two chapters in Japanese, as old programs wrote them: both were called "????" and showed the same pages. */
    @Test
    fun `names in an old encoding stay apart`() {
        val book = book("sjis.cbz")
        val names = book.entries().map { it.name }
        assertEquals(2, names.toSet().size)
        assertContentEquals(page(1), book.read(names.first()))
        assertContentEquals(page(2), book.read(names.last()))
        // how they were noted before, and are by Komga
        val noted = ZipFile.builder().setByteArray(sample("sjis.cbz")).get().use { it.entries.nextElement().name }
        assertFalse(noted in names)
        assertContentEquals(page(1), book.read(noted), noted)
    }

    @Test
    fun `a damaged one is an error, and nothing else`() {
        val whole = sample("bzip2.cbz")
        val damaged = listOf(whole.copyOf(whole.size / 2), ByteArray(0), "<html>404</html>".encodeToByteArray())
        for (bytes in damaged) {
            assertIsNot<UnreadableZipException>(assertFailsWith<IOException> { bookOf(bytes).entries() })
        }
    }

    /** Whatever is wrong in a file, it is an [IOException]: that is what the app expects and explains. */
    @Test
    fun `any byte can be wrong`() {
        for (name in listOf("password-aes.cbz", "password-old.cbz", "bzip2.cbz", "deflate64.cbz", "zip64.cbz")) {
            val whole = sample(name)
            for (place in whole.indices) {
                val bytes = whole.copyOf().also { it[place] = (it[place].toInt() xor 0xFF).toByte() }
                try {
                    val book = ZipBook(listOf("lily")) { SeekableInMemoryByteChannel(bytes) }
                    for (entry in book.entries()) book.read(entry.name)
                } catch (_: IOException) {
                    continue
                }
            }
        }
    }

    private fun troubleOf(block: () -> Unit) = assertFailsWith<UnreadableZipException> { block() }.trouble
}
