// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import org.apache.commons.compress.archivers.zip.ZipFile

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

    private fun open(file: PlatformFile): ZipFile = ZipFile.builder()
        .setFile(file.file)
        .setUseUnicodeExtraFields(true)
        .setIgnoreLocalFileHeader(true)
        .get()
}
