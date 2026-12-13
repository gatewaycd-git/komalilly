// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.File
import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * The pages of solid RAR files, where one can only be unpacked after all before it. The first page that is asked for
 * starts going through the whole book, which puts each page in the app's cache as it comes; a page is there as soon as
 * it is its turn. The last few books stay. The system may clear the cache at any time: what is missing is made again.
 */
internal object SolidRars {
    /** java.io.tmpdir is the app's own cache folder on Android. */
    private val folder by lazy { File(System.getProperty("java.io.tmpdir"), "komalilly-solid-cbr") }
    private val books = mutableMapOf<String, SolidRar>()

    /** [isProtected]: its pages aren't put on disk as they are, see [CacheSeal]. */
    fun read(headers: RarHeaders, entry: RarEntry, isProtected: Boolean, open: () -> SeekableByteChannel): ByteArray {
        val name = nameOf(headers) + if (isProtected) "$SEALED${CacheSeal.session}" else ""
        return book(name, headers, isProtected, open).read(entry)
    }

    @Synchronized
    private fun book(
        name: String,
        headers: RarHeaders,
        isProtected: Boolean,
        open: () -> SeekableByteChannel,
    ): SolidRar {
        val known = books[name]
        if (known == null) makeRoom()
        val book = known ?: SolidRar(File(folder, name), headers.entries, isProtected).also { books[name] = it }
        // the same file may be at another place now: this one is certainly there
        book.open = open
        return book
    }

    /** Goes by what is in the file, so a copy that was replaced is another book. */
    private fun nameOf(headers: RarHeaders): String {
        val about = headers.entries.joinToString("\n") { "${it.name} ${it.size} ${it.checksum} ${it.place}" }
        val hash = MessageDigest.getInstance("SHA-256").digest(about.encodeToByteArray())
        return hash.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun makeRoom() {
        val (useless, usable) = folder.listFiles().orEmpty()
            .partition { SEALED in it.name && !it.name.endsWith(CacheSeal.session) }
        useless.forEach { it.deleteRecursively() }
        val kept = usable.sortedByDescending { it.lastModified() }
        var size = 0L
        kept.forEachIndexed { index, book ->
            size += book.listFiles().orEmpty().sumOf { it.length() }
            val isInUse = books[book.name]?.isUnpacking == true
            if ((index >= MOST_BOOKS - 1 || size > MOST_BYTES) && !isInUse) {
                books.remove(book.name)
                book.deleteRecursively()
            }
        }
    }

    private const val SEALED = "-sealed-"
    private const val MOST_BOOKS = 3
    private const val MOST_BYTES = 500L * 1024 * 1024
}

internal class SolidRar(
    private val folder: File,
    private val entries: List<RarEntry>,
    private val isProtected: Boolean = false,
) {
    private val lock = Object()
    private var trouble: IOException? = null
    private var isFull = false

    @Volatile
    var open: () -> SeekableByteChannel = { throw IOException("No file") }

    @Volatile
    var isUnpacking = false
        private set

    fun read(entry: RarEntry): ByteArray {
        val page = fileOf(entry.index)
        synchronized(lock) {
            if (!page.exists() && !isUnpacking && !isFull) start()
            while (!page.exists() && isUnpacking) lock.wait(1000)
            if (!page.exists() && !isFull) throw trouble ?: IOException("The RAR file is damaged")
        }
        return try {
            page.readBytes().let { if (isProtected) CacheSeal.open(it) else it }
        } catch (e: IOException) {
            // no room to keep it, or the system cleared the cache just now
            unpackOnly(entry) ?: throw e
        }
    }

    private fun fileOf(index: Int) = File(folder, "$index")

    private fun start() {
        isUnpacking = true
        trouble = null
        thread(name = "solid CBR", isDaemon = true) {
            var failed: IOException? = null
            try {
                unpack()
            } catch (e: IOException) {
                failed = e
            } catch (e: OutOfMemoryError) {
                failed = IOException("Not enough memory to unpack this CBR", e)
            } finally {
                synchronized(lock) {
                    trouble = failed
                    isUnpacking = false
                    lock.notifyAll()
                }
            }
        }
    }

    private fun unpack() {
        folder.mkdirs()
        val wanted = entries.map { it.index }.toSet()
        goThrough(open) { index, contents ->
            if (index in wanted) {
                // also one that is there already: the next can only be unpacked after it
                val bytes = contents()
                isFull = isFull || !keep(index, bytes)
                synchronized(lock) { lock.notifyAll() }
            }
            !isFull
        }
    }

    /** Under another name until it is complete. False when there is no room. */
    private fun keep(index: Int, bytes: ByteArray): Boolean {
        val file = fileOf(index)
        if (file.exists()) return true
        val part = File(folder, "$index.part")
        return try {
            part.writeBytes(if (isProtected) CacheSeal.seal(bytes) else bytes)
            part.renameTo(file)
        } catch (_: IOException) {
            part.delete()
            false
        }
    }

    private fun unpackOnly(entry: RarEntry): ByteArray? {
        var found: ByteArray? = null
        goThrough(open) { index, contents ->
            if (index == entry.index) found = contents()
            found == null
        }
        return found
    }
}
