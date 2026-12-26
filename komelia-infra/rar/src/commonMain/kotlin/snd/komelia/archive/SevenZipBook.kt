// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.archive

import org.apache.commons.compress.MemoryLimitException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import snd.komelia.rar.SolidBooks
import snd.komelia.rar.fingerprint
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.channels.SeekableByteChannel

/**
 * A comic in a 7z file (CB7). Nearly all are solid: a page can only be unpacked after all before it, so that is done
 * once and the pages are kept for a while, see [SolidBooks].
 */
internal class SevenZipBook(
    private val passwords: List<String>,
    private val open: () -> SeekableByteChannel,
) : ArchiveBook {

    override fun entries(): List<ArchiveBookEntry> = look().files.map { ArchiveBookEntry(it.name, it.size) }

    override fun opensWith(password: String): Boolean = try {
        filesWith(null)
        true
    } catch (_: PasswordRequiredException) {
        opens(password)
    }

    override fun read(name: String): ByteArray? {
        val book = look()
        val file = book.files.firstOrNull { it.name == name } ?: return null
        val indexes = book.files.map { it.index }.toSet()
        return SolidBooks.read(book.fingerprint, indexes, file.index, isProtected = book.password != null) {
            goThrough(book.password, it)
        }
    }

    /** Gone through once, with nothing kept. */
    override fun readAll(names: Set<String>): Map<String, ByteArray> {
        val book = look()
        val wanted = book.files.filter { it.name in names }.distinctBy { it.name }.associateBy { it.index }
        val found = mutableMapOf<String, ByteArray>()
        if (wanted.isNotEmpty()) goThrough(book.password) { index, contents ->
            wanted[index]?.let { found[it.name] = contents() }
            found.size < wanted.size
        }
        return found
    }

    private class PackedFile(val index: Int, val name: String, val size: Long)

    /** What is known of a file that could be opened. [password]: null when it has none. */
    private class Known(val fingerprint: String, val password: String?, val files: List<PackedFile>)

    /** Kept for the last few files: a password takes a good while to try, by design. */
    private fun look(): Known {
        val fingerprint = open().use(::fingerprint)
        synchronized(known) { known[fingerprint] }
            ?.takeIf { it.password == null || it.password in passwords }
            ?.let { return it }
        val book = try {
            Known(fingerprint, null, filesWith(null))
        } catch (e: PasswordRequiredException) {
            val password = passwords.firstOrNull(::opens) ?: throw UnreadableBookFileException(
                ArchiveTrouble.NEEDS_PASSWORD, "This CB7 is protected with a password", e,
            )
            Known(fingerprint, password, filesWith(password))
        }
        synchronized(known) { known[fingerprint] = book }
        return book
    }

    /** The files in it, with a first look into them: that shows whether they can be unpacked here. */
    private fun filesWith(password: String?): List<PackedFile> = use(password) { archive ->
        val files = archive.entries.withIndex().filter { (_, entry) -> entry.isFile }
        files.firstOrNull()?.let { (_, entry) -> archive.getInputStream(entry).read() }
        files.map { (index, entry) -> PackedFile(index, entry.name.orEmpty().replace('\\', '/'), entry.size) }
    }

    /** The first file has to come out whole: a wrong password gives something else, or nothing. */
    private fun opens(password: String): Boolean = try {
        use(password) { archive ->
            val first = archive.entries.firstOrNull { it.isFile }
            if (first != null) archive.getInputStream(first).use { it.readBytes() }
        }
        true
    } catch (e: UnreadableBookFileException) {
        throw e
    } catch (_: IOException) {
        false
    }

    private fun goThrough(password: String?, each: (index: Int, contents: () -> ByteArray) -> Boolean) =
        use(password) { archive ->
            var index = 0
            var entry = archive.nextEntry
            while (entry != null && (!entry.isFile || each(index) { archive.readWhole() })) {
                entry = archive.nextEntry
                index++
            }
        }

    private fun SevenZFile.readWhole(): ByteArray {
        val out = ByteArrayOutputStream()
        val some = ByteArray(64 * 1024)
        while (true) {
            val count = read(some)
            if (count < 0) return out.toByteArray()
            out.write(some, 0, count)
        }
    }

    private val SevenZArchiveEntry.isFile get() = hasStream() && !isDirectory && !isAntiItem

    private fun <T> use(password: String?, block: (SevenZFile) -> T): T = try {
        readingArchive {
            open().use { channel ->
                val archive = SevenZFile.builder()
                    .setSeekableByteChannel(channel)
                    .setMaxMemoryLimitKiB(MOST_MEMORY_KIB)
                    .apply { if (password != null) setPassword(password.toCharArray()) }
                    .get()
                archive.use(block)
            }
        }
    } catch (e: MemoryLimitException) {
        throw needsMemory(e)
    } catch (e: OutOfMemoryError) {
        throw needsMemory(e)
    } catch (e: IOException) {
        // the library has no exception of its own for it
        if (e.message.orEmpty().startsWith("Unsupported compression method")) throw UnreadableBookFileException(
            ArchiveTrouble.OTHER_PACKING, "This file is packed in a way the app can't unpack", e,
        )
        throw e
    }

    private fun needsMemory(cause: Throwable) = UnreadableBookFileException(
        ArchiveTrouble.NEEDS_MEMORY, "This CB7 needs more memory to unpack than there is for the app", cause,
    )

    companion object {
        private const val MOST = 8

        /** Half of what the app can get, and 4 GB at most: the pages have to be shown, too. */
        private val MOST_MEMORY_KIB =
            (Runtime.getRuntime().maxMemory() / 2 / 1024).coerceAtMost(4L * 1024 * 1024).toInt()

        private val known = object : LinkedHashMap<String, Known>(MOST, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Known>) = size > MOST
        }

        fun isOne(start: ByteArray): Boolean = SevenZFile.matches(start, start.size)
    }
}
