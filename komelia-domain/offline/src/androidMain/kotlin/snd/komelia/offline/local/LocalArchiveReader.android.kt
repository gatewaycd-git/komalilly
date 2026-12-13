// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.mediacontainer.SafSeekableReadByteChannel
import snd.komelia.rar.RarBook
import snd.komelia.rar.RarTrouble
import snd.komelia.rar.UnreadableRarException
import snd.komelia.rar.opensRar
import snd.komelia.rar.rarBookOrNull
import snd.komelia.zip.UnreadableZipException
import snd.komelia.zip.ZipBook
import snd.komelia.zip.ZipTrouble
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files

/** Reads files in app storage directly and those in a picked folder through a seekable channel on the content URI. */
actual class LocalArchiveReader actual constructor(private val passwords: ArchivePasswords) {

    actual fun entries(file: PlatformFile): List<ArchiveEntry> {
        rar(file)?.let { return entriesOf(it) }
        return entriesOf(zip(file))
    }

    actual fun opensWith(file: PlatformFile, password: String): Boolean =
        if (rar(file) != null) opensRar(password) { open(file) } else zip(file).opensWith(password)

    actual fun read(file: PlatformFile, entryName: String): ByteArray? {
        rar(file)?.let { return it.read(entryName) }
        return zip(file).read(entryName)
    }

    actual fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray> {
        rar(file)?.let { return it.readAll(entryNames) }
        return zip(file).readAll(entryNames)
    }

    private fun entriesOf(rar: RarBook): List<ArchiveEntry> = try {
        rar.entries().map { ArchiveEntry(it.name, it.size) }
    } catch (e: UnreadableRarException) {
        val trouble = when (e.trouble) {
            RarTrouble.NEEDS_PASSWORD -> LocalBookTrouble.NEEDS_PASSWORD
            RarTrouble.IS_A_PART -> LocalBookTrouble.IS_A_PART
        }
        throw UnreadableArchiveException(trouble, e)
    }

    private fun entriesOf(zip: ZipBook): List<ArchiveEntry> = try {
        zip.entries().map { ArchiveEntry(it.name, it.size) }
    } catch (e: UnreadableZipException) {
        val trouble = when (e.trouble) {
            ZipTrouble.NEEDS_PASSWORD -> LocalBookTrouble.NEEDS_PASSWORD
            ZipTrouble.OTHER_PACKING -> LocalBookTrouble.OTHER_PACKING
        }
        throw UnreadableArchiveException(trouble, e)
    }

    private fun rar(file: PlatformFile): RarBook? = rarBookOrNull(passwords.known) { open(file) }

    private fun zip(file: PlatformFile) = ZipBook(passwords.known) { open(file) }

    private fun open(file: PlatformFile): SeekableByteChannel = when (val f = file.androidFile) {
        is AndroidFile.FileWrapper -> Files.newByteChannel(f.file.toPath())
        is AndroidFile.UriWrapper -> SafSeekableReadByteChannel(f.uri, FileKit.context)
    }
}
