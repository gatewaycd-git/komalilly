// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

private val logger = KotlinLogging.logger("snd.komelia.OnnxLeftovers")

/**
 * Up to 1.1 the app kept ONNX Runtime and its models (hundreds of MB) in folders of its own. They go, with what is in
 * them; a link in one goes, not what it leads to. A folder with a book in it stays: books are never deleted.
 */
object OnnxLeftovers {
    private val bookEndings = setOf("cbz", "cbr", "cb7", "cbt", "zip", "rar", "7z", "epub", "pdf")

    fun delete(folders: List<File>) = folders.forEach { folder ->
        try {
            deleteFolder(folder.toPath())
        } catch (e: IOException) {
            // in use or not allowed: tried again at the next start
            logger.warn(e) { "$folder could not be deleted" }
        } catch (e: SecurityException) {
            logger.warn(e) { "$folder could not be deleted" }
        }
    }

    private fun deleteFolder(folder: Path) {
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) return
        val attributes = Files.readAttributes(folder, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (isLink(attributes) || !attributes.isDirectory) {
            logger.info { "$folder is not a folder of the app's own: it stays" }
            return
        }
        val books = BookSearch().also { Files.walkFileTree(folder, it) }
        if (books.found != null) {
            logger.warn { "${books.found} looks like a book: $folder stays" }
            return
        }
        Files.walkFileTree(folder, Deleting)
        logger.info { "deleted $folder" }
    }

    /** On Windows a junction is a folder as well as something else, and walking through one would leave the folder. */
    private fun isLink(attributes: BasicFileAttributes) = attributes.isSymbolicLink || attributes.isOther

    private class BookSearch : SimpleFileVisitor<Path>() {
        var found: Path? = null

        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) =
            if (isLink(attrs)) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (isLink(attrs) || file.toFile().extension.lowercase() !in bookEndings) return FileVisitResult.CONTINUE
            found = file
            return FileVisitResult.TERMINATE
        }
    }

    private object Deleting : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (!isLink(attrs)) return FileVisitResult.CONTINUE
            Files.delete(dir)
            return FileVisitResult.SKIP_SUBTREE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            Files.delete(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) throw exc
            Files.delete(dir)
            return FileVisitResult.CONTINUE
        }
    }
}
