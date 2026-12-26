// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import snd.komelia.archive.ArchiveBook
import snd.komelia.archive.ArchiveTrouble
import snd.komelia.archive.UnreadableBookFileException
import snd.komelia.archive.archiveBook
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.mediacontainer.SafSeekableReadByteChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files

/** Reads files in app storage directly and those in a picked folder through a seekable channel on the content URI. */
actual class LocalArchiveReader actual constructor(private val passwords: ArchivePasswords) {

    actual fun entries(file: PlatformFile): List<ArchiveEntry> = try {
        book(file).entries().map { ArchiveEntry(it.name, it.size) }
    } catch (e: UnreadableBookFileException) {
        val trouble = when (e.trouble) {
            ArchiveTrouble.NEEDS_PASSWORD -> LocalBookTrouble.NEEDS_PASSWORD
            ArchiveTrouble.IS_A_PART -> LocalBookTrouble.IS_A_PART
            ArchiveTrouble.OTHER_PACKING -> LocalBookTrouble.OTHER_PACKING
            ArchiveTrouble.NEEDS_MEMORY -> LocalBookTrouble.NEEDS_MEMORY
        }
        throw UnreadableArchiveException(trouble, e)
    }

    actual fun opensWith(file: PlatformFile, password: String): Boolean = book(file).opensWith(password)

    actual fun read(file: PlatformFile, entryName: String): ByteArray? = book(file).read(entryName)

    actual fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray> =
        book(file).readAll(entryNames)

    private fun book(file: PlatformFile): ArchiveBook = archiveBook(passwords.known) { open(file) }

    private fun open(file: PlatformFile): SeekableByteChannel = when (val f = file.androidFile) {
        is AndroidFile.FileWrapper -> Files.newByteChannel(f.file.toPath())
        is AndroidFile.UriWrapper -> SafSeekableReadByteChannel(f.uri, FileKit.context)
    }
}
