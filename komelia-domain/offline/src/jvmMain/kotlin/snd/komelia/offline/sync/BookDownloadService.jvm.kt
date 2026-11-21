// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.delete
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered
import snd.jni.DesktopPlatform
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.outputStream

internal actual suspend fun prepareOutput(
    downloadRoot: PlatformFile,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {

    val filePath = when (DesktopPlatform.Current) {
        DesktopPlatform.Windows -> downloadRoot.file.toPath()
            .resolve(serverName.removeIllegalWindowsPathChars())
            .resolve(libraryName.removeIllegalWindowsPathChars())
            .resolve(seriesName.removeIllegalWindowsPathChars())
            .resolve(bookFileName.removeIllegalWindowsPathChars())

        else -> downloadRoot.file.toPath()
            .resolve(serverName)
            .resolve(libraryName)
            .resolve(seriesName)
            .resolve(bookFileName)
    }

    filePath.parent.createDirectories()
    val partPath = filePath.resolveSibling(filePath.fileName.toString() + PARTIAL_DOWNLOAD_SUFFIX)
    val replacesExisting = filePath.exists()
    val sink = partPath.outputStream().asSink().buffered()

    return object : DownloadTarget {
        override val sink: Sink = sink
        override val replacesExisting = replacesExisting

        override suspend fun commit(): PlatformFile {
            try {
                Files.move(partPath, filePath, StandardCopyOption.ATOMIC_MOVE)
            } catch (ignored: AtomicMoveNotSupportedException) {
                Files.move(partPath, filePath, StandardCopyOption.REPLACE_EXISTING)
            }
            return PlatformFile(filePath.toFile())
        }

        override suspend fun discard() {
            partPath.deleteIfExists()
        }
    }
}


private val windowsReservedChars = "[<>:\"/|?*\u0000-\u001F]|[. ]$".toRegex()
private fun String.removeIllegalWindowsPathChars(): String {
    return this.replace(windowsReservedChars, "")
}


internal actual suspend fun deleteFile(file: PlatformFile) {
    file.delete(false)
}

internal actual fun PlatformFile.locationKey(): String = this.file.absoluteFile.normalize().path
