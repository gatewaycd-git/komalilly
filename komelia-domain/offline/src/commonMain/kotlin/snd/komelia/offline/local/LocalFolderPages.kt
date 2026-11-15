// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.offline.mediacontainer.DivinaExtractor

/**
 * Pages of an image-folder book. The scanner stores each page's own location key as its file name, so a page is
 * read straight from that key: no folder search, which matters on Android where finding a file by name is slow.
 * Keys are checked to lie inside the book's folder, so a page entry can never point anywhere else.
 */
class LocalFolderPages(private val access: LocalFolderAccess) : DivinaExtractor {
    override fun mediaTypes(): List<String> = listOf(MEDIA_TYPE)

    override fun getEntryBytes(file: PlatformFile, entryName: String): ByteArray {
        // compared as plain paths: through a picked folder (Android) the keys are document URIs whose own slashes
        // are encoded, so a page's key isn't its folder's key followed by "/"
        val folder = access.comparablePath(access.locationKey(file))
        val page = access.comparablePath(entryName)
        check(LocalFolderGuard.isInside(page, folder) && page != folder) { "Page is outside its book" }
        return access.readBytes(entryName)
    }

    companion object {
        const val MEDIA_TYPE = "application/x-komalilly-image-folder"
    }
}
