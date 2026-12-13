// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.offline.local.LocalArchiveReader

class EpubArchiveExtractor(private val archives: LocalArchiveReader) : EpubExtractor {
    override fun getEntryBytes(file: PlatformFile, entryName: String): ByteArray =
        archives.read(file, entryName) ?: error("zip entry does not exist: $entryName")
}
