// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.archive

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarFile
import org.apache.commons.compress.archivers.tar.TarUtils
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.charset.CharacterCodingException

/** A comic in a TAR file (CBT). Nothing in it is packed, so each page is read from its place. */
internal class TarBook(private val open: () -> SeekableByteChannel) : ArchiveBook {

    override fun entries(): List<ArchiveBookEntry> = use { tar ->
        filesIn(tar).map { ArchiveBookEntry(nameOf(it), it.size) }
    }

    /** It never has one. */
    override fun opensWith(password: String): Boolean = true

    override fun read(name: String): ByteArray? = readAll(setOf(name))[name]

    override fun readAll(names: Set<String>): Map<String, ByteArray> = use { tar ->
        // of two with one name the last counts: it was added later, in place of the first
        filesIn(tar).associateBy(::nameOf).filterKeys { it in names }
            .mapValues { (_, file) -> tar.getInputStream(file).use { it.readBytes() } }
    }

    private fun filesIn(tar: TarFile): List<TarArchiveEntry> = tar.entries.filter { it.isFile }

    /** Taken byte by byte first: names that aren't UTF-8 would all become "????", and pages the same one. */
    private fun nameOf(file: TarArchiveEntry): String {
        val name = file.name
        if (name.any { it > LAST_BYTE }) return name    // a newer TAR also has them as Unicode
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(name.toByteArray(Charsets.ISO_8859_1))).toString()
        } catch (_: CharacterCodingException) {
            name
        }
    }

    private fun <T> use(block: (TarFile) -> T): T = readingArchive {
        val channel = open()
        channel.use { block(TarFile(it, BLOCK, RECORD, Charsets.ISO_8859_1.name(), true)) }
    }

    companion object {
        /** So much of a file's beginning tells whether it is one. */
        const val START = 512
        private const val RECORD = 512
        private const val BLOCK = 10240
        private const val LAST_BYTE = '\u00FF'

        /** By the checksum of its first header, which the oldest ones have, too. */
        fun isOne(start: ByteArray): Boolean = try {
            start[0] != 0.toByte() && TarUtils.verifyCheckSum(start.copyOf(START))
        } catch (_: IllegalArgumentException) {
            false    // where the checksum would be there isn't even a number
        }
    }
}

/** What a damaged file brings the unpacker to, other than an [IOException], is one as well: it says what it is. */
internal fun <T> readingArchive(block: () -> T): T = try {
    block()
} catch (e: RuntimeException) {
    throw IOException("The file is damaged", e)
}
