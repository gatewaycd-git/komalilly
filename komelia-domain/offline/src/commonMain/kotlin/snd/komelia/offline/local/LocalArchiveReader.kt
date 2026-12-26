// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/** A file inside a zip-based book (CBZ, ZIP, EPUB), or one in a RAR, 7z or TAR file (CBR, CB7, CBT). */
data class ArchiveEntry(val name: String, val size: Long)

/**
 * Nothing is wrong with the file, but it can't be read. [trouble]: one of
 * [snd.komelia.komga.api.model.LocalBookTrouble].
 */
class UnreadableArchiveException(val trouble: String, cause: Throwable) : Exception(cause.message, cause)

/** Lists and reads the files inside such a book. Goes by what is in it: many a CBR is a ZIP, and the reverse. */
expect class LocalArchiveReader(passwords: ArchivePasswords = ArchivePasswords()) {
    /**
     * Every file in the archive (folders left out), in archive order. An [UnreadableArchiveException] when there is no
     * way in.
     */
    fun entries(file: PlatformFile): List<ArchiveEntry>

    /** Whether [password] opens this book, whatever is known of it so far; also true when it needs none. */
    fun opensWith(file: PlatformFile, password: String): Boolean

    /** One file's bytes, or null when the archive has no such entry. */
    fun read(file: PlatformFile, entryName: String): ByteArray?

    /**
     * Several at once, without those that don't exist: a solid CBR or a CB7 can only be unpacked from its beginning,
     * so that is done once for all of them.
     */
    fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray>
}
