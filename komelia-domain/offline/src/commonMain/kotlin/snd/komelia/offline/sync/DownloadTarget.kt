// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.io.Sink

/**
 * Where a book download is written.
 *
 * Data goes to a temporary `.part` file next to the final one. Only [commit] moves it into place, so a failed,
 * cancelled or interrupted download never damages an existing downloaded copy, and a half-written file never
 * appears under the book's real file name.
 */
internal interface DownloadTarget {
    /** Sink writing to the temporary file. */
    val sink: Sink

    /** Whether a downloaded copy already existed at the final location when the download started. */
    val replacesExisting: Boolean

    /** Replaces the final file with the finished temporary file and returns the final file. */
    suspend fun commit(): PlatformFile

    /** Deletes the temporary file. An existing downloaded copy is left untouched, and so is a committed file. */
    suspend fun discard()
}

internal const val PARTIAL_DOWNLOAD_SUFFIX = ".part"
