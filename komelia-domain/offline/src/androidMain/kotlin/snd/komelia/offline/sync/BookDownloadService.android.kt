// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import io.github.vinceglb.filekit.delete
import kotlinx.coroutines.sync.withLock
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private val logger = KotlinLogging.logger("snd.komelia.offline.sync.DownloadTarget")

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
            moveIntoPlace(partFile, bookFile)
            return PlatformFile(bookFile)
        }

        override suspend fun discard() {
            partFile.delete()
        }
    }
}

/** A download folder of plain files, for storage that can't replace a file in one step. */
internal class DownloadFilesIn(private val folder: File) : DownloadFolder<File> {
    override fun find(name: String): File? = folder.resolve(name).takeIf { it.isFile }

    override fun rename(file: File, name: String): File? {
        val target = folder.resolve(name)
        return try {
            Files.move(file.toPath(), target.toPath())
            target
        } catch (e: IOException) {
            logger.warn(e) { "Can't rename $file to $name" }
            null
        }
    }

    override fun delete(file: File): Boolean = file.delete()
}

/** [part] becomes [book], in one step where the storage can. */
private fun moveIntoPlace(part: File, book: File) {
    try {
        Files.move(part.toPath(), book.toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: AtomicMoveNotSupportedException) {
        logger.info { "Not in one step: ${e.message}" }
        DownloadFilesIn(checkNotNull(book.parentFile)).putInPlace(part, book.name)
    } catch (e: IOException) {
        // the book is open in another program, say
        throw DownloadNotSavedException(book.name, e)
    }
}

/** A download folder below the folder picked on Android, whose storage has no replacing of a file by another. */
internal class SafDownloadFolder(private val folder: DocumentFile) : DownloadFolder<DocumentFile> {
    override fun find(name: String): DocumentFile? = folder.listFiles().firstOrNull { it.isFile && it.name == name }

    /** The storage gives a renamed file a new address; the DocumentFile has that one afterwards. */
    override fun rename(file: DocumentFile, name: String): DocumentFile? = file.takeIf { it.renameTo(name) }
    override fun delete(file: DocumentFile): Boolean = file.delete()
}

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

    val (seriesDirectory, partFile, replacesExisting) = downloadPlacingMutex.withLock {
        val seriesDirectory = tree
            .createSafDirectoryOrThrow(serverName)
            .createSafDirectoryOrThrow(libraryName)
            .createSafDirectoryOrThrow(seriesName)

        if (SafDownloadFolder(seriesDirectory).putBackLeftAside(bookFileName))
            logger.info { "$bookFileName was still aside from a download that was cut off" }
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

        private var isInPlace = false

        override suspend fun commit(): PlatformFile = downloadPlacingMutex.withLock {
            val placed = SafDownloadFolder(seriesDirectory).putInPlace(partFile, bookFileName)
            isInPlace = true
            PlatformFile(placed.uri)
        }

        override suspend fun discard() {
            // renamed, it is the book: it used to be deleted when something failed after it was in its place
            if (!isInPlace) partFile.delete()
        }
    }
}

private fun DocumentFile.createSafDirectoryOrThrow(directoryName: String): DocumentFile {
    return this.listFiles().firstOrNull { it.isDirectory && it.name == directoryName }
        ?: this.createDirectory(directoryName)
        ?: error("Can't create subdirectory in ${this.uri}")
}
