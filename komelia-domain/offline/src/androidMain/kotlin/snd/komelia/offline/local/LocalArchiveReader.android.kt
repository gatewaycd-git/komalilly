// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import org.apache.commons.compress.archivers.zip.ZipFile
import snd.komelia.offline.mediacontainer.SafSeekableReadByteChannel

/** Reads zips in app storage directly and zips in a picked folder through a seekable channel on the content URI. */
actual class LocalArchiveReader actual constructor() {

    actual fun entries(file: PlatformFile): List<ArchiveEntry> = open(file).use { zip ->
        zip.entries.asSequence()
            .filterNot { it.isDirectory }
            .map { ArchiveEntry(it.name, it.size.coerceAtLeast(0)) }
            .toList()
    }

    actual fun read(file: PlatformFile, entryName: String): ByteArray? = open(file).use { zip ->
        zip.getEntry(entryName)?.let { entry -> zip.getInputStream(entry).use { it.readBytes() } }
    }

    private fun open(file: PlatformFile): ZipFile {
        val builder = ZipFile.builder()
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
        when (val f = file.androidFile) {
            is AndroidFile.FileWrapper -> builder.setFile(f.file)
            is AndroidFile.UriWrapper ->
                builder.setSeekableByteChannel(SafSeekableReadByteChannel(f.uri, FileKit.context))
        }
        return builder.get()
    }
}
