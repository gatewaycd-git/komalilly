// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.archive

import snd.komelia.rar.RarBook
import snd.komelia.rar.RarTrouble
import snd.komelia.rar.UnreadableRarException
import snd.komelia.rar.opensRar
import snd.komelia.rar.rarBookOrNull
import snd.komelia.rar.startOf
import snd.komelia.zip.UnreadableZipException
import snd.komelia.zip.ZipBook
import snd.komelia.zip.ZipTrouble
import java.io.IOException
import java.nio.channels.SeekableByteChannel

enum class ArchiveTrouble {
    NEEDS_PASSWORD,

    /** Only one part of a book that was split into several files. */
    IS_A_PART,

    /** Packed in a way the app doesn't know. */
    OTHER_PACKING,

    /** Unpacking it takes more memory than the app gets on this device. */
    NEEDS_MEMORY,
}

/** The file isn't damaged, but can't be read. */
class UnreadableBookFileException(val trouble: ArchiveTrouble, message: String, cause: Throwable? = null) :
    IOException(message, cause)

data class ArchiveBookEntry(val name: String, val size: Long)

/** A book that is several files in one. Each of these throws an [IOException] when the file can't be read. */
interface ArchiveBook {
    /** Its files, which can be read; an [UnreadableBookFileException] when they can't. */
    fun entries(): List<ArchiveBookEntry>

    /** Whether [password] opens it; also when it has none. */
    fun opensWith(password: String): Boolean

    /** Null when there is no such file. */
    fun read(name: String): ByteArray?

    /** Several at once; those that don't exist are left out. */
    fun readAll(names: Set<String>): Map<String, ByteArray>
}

/**
 * The book in a file, by what is in it and not by its name: many a CBR is a ZIP. What is none of the others is taken
 * for a ZIP, which says what is the matter with it. [open] gives the file anew each time, at its beginning; what it
 * gives is closed here. A protected one is read with the password of it that is among [passwords].
 */
fun archiveBook(passwords: List<String> = emptyList(), open: () -> SeekableByteChannel): ArchiveBook {
    val start = startOf(TarBook.START, open)
    return when {
        SevenZipBook.isOne(start) -> SevenZipBook(passwords, open)
        TarBook.isOne(start) -> TarBook(open)
        else -> rarBookOrNull(passwords, open)?.let { RarArchive(it, open) } ?: ZipArchive(ZipBook(passwords, open))
    }
}

private class RarArchive(private val rar: RarBook, private val open: () -> SeekableByteChannel) : ArchiveBook {
    override fun entries() = saying { rar.entries().map { ArchiveBookEntry(it.name, it.size) } }
    override fun opensWith(password: String) = opensRar(password, open)
    override fun read(name: String) = saying { rar.read(name) }
    override fun readAll(names: Set<String>) = saying { rar.readAll(names) }

    private fun <T> saying(block: () -> T): T = try {
        block()
    } catch (e: UnreadableRarException) {
        val trouble = when (e.trouble) {
            RarTrouble.NEEDS_PASSWORD -> ArchiveTrouble.NEEDS_PASSWORD
            RarTrouble.IS_A_PART -> ArchiveTrouble.IS_A_PART
        }
        throw UnreadableBookFileException(trouble, e.message.orEmpty(), e)
    }
}

private class ZipArchive(private val zip: ZipBook) : ArchiveBook {
    override fun entries() = saying { zip.entries().map { ArchiveBookEntry(it.name, it.size) } }
    override fun opensWith(password: String) = zip.opensWith(password)
    override fun read(name: String) = saying { zip.read(name) }
    override fun readAll(names: Set<String>) = saying { zip.readAll(names) }

    private fun <T> saying(block: () -> T): T = try {
        block()
    } catch (e: UnreadableZipException) {
        val trouble = when (e.trouble) {
            ZipTrouble.NEEDS_PASSWORD -> ArchiveTrouble.NEEDS_PASSWORD
            ZipTrouble.OTHER_PACKING -> ArchiveTrouble.OTHER_PACKING
        }
        throw UnreadableBookFileException(trouble, e.message.orEmpty(), e)
    }
}
