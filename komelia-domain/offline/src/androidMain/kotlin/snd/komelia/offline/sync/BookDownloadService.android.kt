// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import io.github.vinceglb.filekit.delete
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption


internal actual suspend fun prepareOutput(
    downloadRoot: PlatformFile,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {
    return when (val androidFile = downloadRoot.androidFile) {
        is AndroidFile.FileWrapper -> prepareFileTarget(
            rootDirectory = androidFile.file,
            serverName = serverName,
            libraryName = libraryName,
            seriesName = seriesName,
            bookFileName = bookFileName,
        )

        is AndroidFile.UriWrapper -> prepareSafTarget(
            rootUri = androidFile.uri,
            serverName = serverName,
            libraryName = libraryName,
            seriesName = seriesName,
            bookFileName = bookFileName,
        )
    }
}

internal actual suspend fun deleteFile(file: PlatformFile) {
    file.delete(false)
}

internal actual fun PlatformFile.locationKey(): String = when (val androidFile = this.androidFile) {
    is AndroidFile.FileWrapper -> androidFile.file.absolutePath
    is AndroidFile.UriWrapper -> androidFile.uri.toString()
}

private fun prepareFileTarget(
    rootDirectory: File,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {
    val seriesDirectory = rootDirectory.resolve(serverName).resolve(libraryName).resolve(seriesName)
    seriesDirectory.mkdirs()

    val bookFile = seriesDirectory.resolve(bookFileName)
    val partFile = seriesDirectory.resolve(bookFileName + PARTIAL_DOWNLOAD_SUFFIX)
    val replacesExisting = bookFile.exists()
    val sink = partFile.outputStream().asSink().buffered()

    return object : DownloadTarget {
        override val sink: Sink = sink
        override val replacesExisting = replacesExisting

        override suspend fun commit(): PlatformFile {
            try {
                Files.move(partFile.toPath(), bookFile.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (ignored: AtomicMoveNotSupportedException) {
                Files.move(partFile.toPath(), bookFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return PlatformFile(bookFile)
        }

        override suspend fun discard() {
            partFile.delete()
        }
    }
}

private val fileCreateMutex = Mutex()
private suspend fun prepareSafTarget(
    rootUri: Uri,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget {
    val context = FileKit.context
    val tree = DocumentFile.fromTreeUri(context, rootUri)
        ?: error("Can't get document tree $rootUri")
    val partFileName = bookFileName + PARTIAL_DOWNLOAD_SUFFIX

    val (seriesDirectory, partFile, replacesExisting) = fileCreateMutex.withLock {
        val seriesDirectory = tree
            .createSafDirectoryOrThrow(serverName)
            .createSafDirectoryOrThrow(libraryName)
            .createSafDirectoryOrThrow(seriesName)

        val files = seriesDirectory.listFiles()
        // leftover from an interrupted download
        files.firstOrNull { it.isFile && it.name == partFileName }?.delete()
        val replacesExisting = files.any { it.isFile && it.name == bookFileName }

        val partFile = seriesDirectory.createFile("application/octet-stream", partFileName)
            ?: error("Can't create file in directory ${seriesDirectory.uri}")
        Triple(seriesDirectory, partFile, replacesExisting)
    }

    val outputStream = context.contentResolver.openOutputStream(partFile.uri)
        ?: error("Can't write to file ${partFile.uri}")

    return object : DownloadTarget {
        override val sink: Sink = outputStream.asSink().buffered()
        override val replacesExisting = replacesExisting

        override suspend fun commit(): PlatformFile = fileCreateMutex.withLock {
            // SAF has no atomic replace: remove the old copy only now that the new one is complete
            seriesDirectory.listFiles().firstOrNull { it.isFile && it.name == bookFileName }?.delete()
            if (!partFile.renameTo(bookFileName)) error("Can't rename ${partFile.uri} to $bookFileName")
            PlatformFile(partFile.uri)
        }

        override suspend fun discard() {
            partFile.delete()
        }
    }
}

private fun DocumentFile.createSafDirectoryOrThrow(directoryName: String): DocumentFile {
    return this.listFiles().firstOrNull { it.isDirectory && it.name == directoryName }
        ?: this.createDirectory(directoryName)
        ?: error("Can't create subdirectory in ${this.uri}")
}
