// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.delete
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered
import snd.jni.DesktopPlatform
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.outputStream

private val logger = KotlinLogging.logger("snd.komelia.offline.sync.DownloadTarget")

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
            moveIntoPlace(partPath.toFile(), filePath.toFile())
            return PlatformFile(filePath.toFile())
        }

        override suspend fun discard() {
            partPath.deleteIfExists()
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

private val windowsReservedChars = "[<>:\"/|?*\u0000-\u001F]|[. ]$".toRegex()
private fun String.removeIllegalWindowsPathChars(): String {
    return this.replace(windowsReservedChars, "")
}


internal actual suspend fun deleteFile(file: PlatformFile) {
    file.delete(false)
}

internal actual fun PlatformFile.locationKey(): String = this.file.absoluteFile.normalize().path
