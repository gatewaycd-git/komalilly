// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile

internal actual suspend fun prepareOutput(
    downloadRoot: PlatformFile,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {
    TODO("Not yet implemented")
}

internal actual suspend fun deleteFile(file: PlatformFile) {
}

internal actual fun PlatformFile.locationKey(): String = toString()
