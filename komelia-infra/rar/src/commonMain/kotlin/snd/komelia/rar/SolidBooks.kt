// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Goes from an archive's first file to its last, as long as the function it is given says to go on. */
internal typealias GoThrough = (each: (index: Int, contents: () -> ByteArray) -> Boolean) -> Unit

/**
 * The pages of solid RAR files and of 7z files, where one can only be unpacked after all before it. The first page that
 * is asked for starts going through the whole book, which puts each page in the app's cache as it comes; one is there
 * as soon as it is its turn. The last few books stay. The system may clear the cache at any time: what is missing is
 * made again.
 */
internal object SolidBooks {
    /** java.io.tmpdir is the app's own cache folder on Android. */
    private val folder by lazy { File(System.getProperty("java.io.tmpdir"), "komalilly-solid-cbr") }
    private val books = mutableMapOf<String, SolidBook>()

    /**
     * The file at [index], one of [indexes]. [about]: what tells this book from any other, so that a copy that was
     * replaced is another book. [isProtected]: its pages aren't put on disk as they are, see [CacheSeal].
     */
    fun read(about: String, indexes: Set<Int>, index: Int, isProtected: Boolean, goThrough: GoThrough): ByteArray {
        val name = nameOf(about) + if (isProtected) "$SEALED${CacheSeal.session}" else ""
        return book(name, indexes, isProtected, goThrough).read(index)
    }

    @Synchronized
    private fun book(name: String, indexes: Set<Int>, isProtected: Boolean, goThrough: GoThrough): SolidBook {
        val known = books[name]
        if (known == null) makeRoom()
        val book = known ?: SolidBook(File(folder, name), indexes, isProtected).also { books[name] = it }
        // the same file may be at another place now: this one is certainly there
        book.goThrough = goThrough
        return book
    }

    private fun nameOf(about: String): String {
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

internal class SolidBook(
    private val folder: File,
    private val indexes: Set<Int>,
    private val isProtected: Boolean = false,
) {
    private val lock = Object()
    private var trouble: IOException? = null
    private var isFull = false

    @Volatile
    var goThrough: GoThrough = { throw IOException("No file") }

    @Volatile
    var isUnpacking = false
        private set

    fun read(index: Int): ByteArray {
        val page = fileOf(index)
        synchronized(lock) {
            if (!page.exists() && !isUnpacking && !isFull) start()
            while (!page.exists() && isUnpacking) lock.wait(1000)
            if (!page.exists() && !isFull) throw trouble ?: IOException("The file is damaged")
        }
        // null: no room to keep it, or the system cleared the cache just now
        val bytes = patiently { if (page.exists()) page.readBytes() else null }
            ?: return unpackOnly(index) ?: throw IOException("The file is damaged")
        return if (isProtected) CacheSeal.open(bytes) else bytes
    }

    private fun fileOf(index: Int) = File(folder, "$index")

    private fun start() {
        isUnpacking = true
        trouble = null
        thread(name = "solid book", isDaemon = true) {
            var failed: IOException? = null
            try {
                unpack()
            } catch (e: IOException) {
                failed = e
            } catch (e: OutOfMemoryError) {
                failed = IOException("Not enough memory to unpack this book", e)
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
        goThrough { index, contents ->
            if (index in indexes) {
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
            patiently { true.takeIf { part.renameTo(file) } } ?: false
        } catch (_: IOException) {
            part.delete()
            false
        }
    }

    /**
     * On Windows a virus scanner holds a new file for a moment. Giving up at once would mean to go through the whole
     * book again for each page.
     */
    private fun <T : Any> patiently(attempt: () -> T?): T? {
        repeat(TRIES) { count ->
            if (count > 0) Thread.sleep(WAIT_MS)
            try {
                attempt()?.let { return it }
            } catch (_: IOException) {
                // held just now, or gone: the next look tells
            }
        }
        return null
    }

    private fun unpackOnly(wanted: Int): ByteArray? {
        var found: ByteArray? = null
        goThrough { index, contents ->
            if (index == wanted) found = contents()
            found == null
        }
        return found
    }

    private companion object {
        const val TRIES = 5
        const val WAIT_MS = 20L
    }
}
