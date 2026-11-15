// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/** A file inside a zip-based book (CBZ, ZIP, EPUB). */
data class ArchiveEntry(val name: String, val size: Long)

/** Lists and reads the files inside a zip-based book, without unpacking it. */
expect class LocalArchiveReader() {
    /** Every file in the archive (folders left out), in archive order. */
    fun entries(file: PlatformFile): List<ArchiveEntry>

    /** One file's bytes, or null when the archive has no such entry. */
    fun read(file: PlatformFile, entryName: String): ByteArray?
}
