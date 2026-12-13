// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/** A file inside a zip-based book (CBZ, ZIP, EPUB), or one in a RAR file (CBR). */
data class ArchiveEntry(val name: String, val size: Long)

/** Lists and reads the files inside such a book. Goes by what is in it: many a CBR is a ZIP, and the reverse. */
expect class LocalArchiveReader() {
    /** Every file in the archive (folders left out), in archive order. */
    fun entries(file: PlatformFile): List<ArchiveEntry>

    /** One file's bytes, or null when the archive has no such entry. */
    fun read(file: PlatformFile, entryName: String): ByteArray?

    /**
     * Several at once, without those that don't exist: a solid CBR can only be unpacked from its beginning, so that
     * is done once for all of them.
     */
    fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray>
}
