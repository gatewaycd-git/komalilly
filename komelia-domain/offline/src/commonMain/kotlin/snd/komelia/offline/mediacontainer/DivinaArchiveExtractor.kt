// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.offline.local.LocalArchiveReader

/** Pages of comics in one file: CBZ and CBR. */
class DivinaArchiveExtractor(private val archives: LocalArchiveReader) : DivinaExtractor {
    override fun mediaTypes(): List<String> = listOf("application/zip", RAR_MEDIA_TYPE)

    override fun getEntryBytes(file: PlatformFile, entryName: String): ByteArray =
        archives.read(file, entryName) ?: error("The file has no page named $entryName")
}

const val RAR_MEDIA_TYPE = "application/x-rar-compressed"

/**
 * Komga calls a CBR [RAR_MEDIA_TYPE], with "; version=4" or "; version=5" for newer ones; "application/vnd.rar" is the
 * registered name, in case a server uses it.
 */
fun isRarBook(mediaType: String?): Boolean {
    val type = mediaType?.trim()?.lowercase() ?: return false
    return type.startsWith("application/x-rar") || type.startsWith("application/vnd.rar")
}
