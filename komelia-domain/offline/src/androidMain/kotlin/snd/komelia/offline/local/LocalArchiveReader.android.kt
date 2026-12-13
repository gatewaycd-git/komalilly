// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import org.apache.commons.compress.archivers.zip.ZipFile
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.mediacontainer.SafSeekableReadByteChannel
import snd.komelia.rar.RarBook
import snd.komelia.rar.RarTrouble
import snd.komelia.rar.UnreadableRarException
import snd.komelia.rar.opensRar
import snd.komelia.rar.rarBookOrNull
import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files

/** Reads files in app storage directly and those in a picked folder through a seekable channel on the content URI. */
actual class LocalArchiveReader actual constructor(private val passwords: ArchivePasswords) {

    actual fun entries(file: PlatformFile): List<ArchiveEntry> {
        rar(file)?.let { return entriesOf(it) }
        return zip(file).use { zip ->
            zip.entries.asSequence()
                .filterNot { it.isDirectory }
                .map { ArchiveEntry(it.name, it.size.coerceAtLeast(0)) }
                .toList()
        }
    }

    actual fun opensWith(file: PlatformFile, password: String): Boolean =
        rar(file) == null || opensRar(password) { open(file) }

    actual fun read(file: PlatformFile, entryName: String): ByteArray? {
        rar(file)?.let { return it.read(entryName) }
        return zip(file).use { zip -> zip.read(entryName) }
    }

    actual fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray> {
        rar(file)?.let { return it.readAll(entryNames) }
        return zip(file).use { zip ->
            entryNames.mapNotNull { name -> zip.read(name)?.let { name to it } }.toMap()
        }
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

    private fun ZipFile.read(name: String): ByteArray? =
        getEntry(name)?.let { entry -> getInputStream(entry).use { it.readBytes() } }

    private fun rar(file: PlatformFile): RarBook? = rarBookOrNull(passwords.known) { open(file) }

    private fun zip(file: PlatformFile): ZipFile {
        val channel = open(file)
        return try {
            ZipFile.builder()
                .setSeekableByteChannel(channel)
                .setUseUnicodeExtraFields(true)
                .setIgnoreLocalFileHeader(true)
                .get()
        } catch (e: IOException) {
            channel.close()
            throw e
        }
    }

    private fun open(file: PlatformFile): SeekableByteChannel = when (val f = file.androidFile) {
        is AndroidFile.FileWrapper -> Files.newByteChannel(f.file.toPath())
        is AndroidFile.UriWrapper -> SafSeekableReadByteChannel(f.uri, FileKit.context)
    }
}
