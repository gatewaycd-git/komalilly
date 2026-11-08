// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Instant

data class OfflineBook(
    val id: KomgaBookId,
    val seriesId: KomgaSeriesId,
    val libraryId: KomgaLibraryId,
    val name: String,
    val number: Int,
    val deleted: Boolean,
    val fileHash: String,
    val oneshot: Boolean,
    val url: String,

    val size: String,
    val sizeBytes: Long,
    val created: Instant,
    val lastModified: Instant,

    val remoteFileLastModified: Instant,
    val localFileLastModified: Instant,
    val remoteUnavailable: Boolean,
    val fileDownloadPath: PlatformFile,
    /**
     * False for metadata-only entries: books of a partly downloaded series kept so offline mode can list them
     * as unavailable. Their [fileDownloadPath] is a placeholder and must not be read or deleted.
     */
    val fileDownloaded: Boolean = true,
) {

    fun markRemoteUnavailable(): OfflineBook {
        return copy(remoteUnavailable = true)
    }

    /** This book as a metadata-only entry: listed offline as unavailable, without a file. */
    fun toMetadataOnly(): OfflineBook = copy(fileDownloaded = false, fileDownloadPath = metadataOnlyPath())

    companion object {
        /** Placeholder [fileDownloadPath] of metadata-only books. Never read or delete it. */
        fun metadataOnlyPath(): PlatformFile = metadataOnlyPlaceholderFile()
    }


}
