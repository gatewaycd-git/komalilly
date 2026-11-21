// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.io.Sink

// the web app has no offline downloads; this target fails if anything tries to use it
internal actual suspend fun prepareOutput(
    downloadRoot: PlatformFile,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {
    return UnsupportedDownloadTarget
}

private object UnsupportedDownloadTarget : DownloadTarget {
    override val sink: Sink get() = throw UnsupportedOperationException("Downloads are not supported on web")
    override val replacesExisting: Boolean = false
    override suspend fun commit(): PlatformFile = throw UnsupportedOperationException(
        "Downloads are not supported on web"
    )
    override suspend fun discard() {}
}

internal actual suspend fun deleteFile(file: PlatformFile) {
    // nothing to delete: the web version doesn't download books
}

internal actual fun PlatformFile.locationKey(): String = toString()
