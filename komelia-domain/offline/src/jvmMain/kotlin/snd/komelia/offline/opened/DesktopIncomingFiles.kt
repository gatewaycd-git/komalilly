// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

import snd.komelia.offline.local.PlaceNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.local.LocalEntry
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/**
 * fork (20 Dec): a file the computer's file manager asks to have opened ("Open with", or a double click on a comic).
 * It is read where it is, always: on a computer a file is a path, never a stream to copy first. Only ever read.
 */
object DesktopIncomingFiles {
    private const val SAMPLE = 64 * 1024
    private const val FINGERPRINT_LETTERS = 32
    private val KNOWN_ENDINGS = setOf("cbz", "zip", "cbr", "rar", "pdf", "epub")

    /** Throws [IncomingFileException], with what is wrong in plain words. */
    suspend fun read(pathText: String): IncomingFile = withContext(Dispatchers.IO) {
        try {
            val path = Path.of(pathText).toAbsolutePath().normalize()
            if (Files.notExists(path)) throw IncomingFileException(IncomingTrouble.GONE)
            if (!Files.isRegularFile(path)) throw IncomingFileException(IncomingTrouble.NOT_A_BOOK)
            FileChannel.open(path, StandardOpenOption.READ).use { channel -> incoming(path, channel) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IncomingFileException) {
            throw e
        } catch (e: InvalidPathException) {
            throw IncomingFileException(IncomingTrouble.GONE, e)
        } catch (e: NoSuchFileException) {
            throw IncomingFileException(IncomingTrouble.GONE, e)
        } catch (e: AccessDeniedException) {
            throw IncomingFileException(IncomingTrouble.NO_ACCESS, e)
        } catch (e: SecurityException) {
            throw IncomingFileException(IncomingTrouble.NO_ACCESS, e)
        } catch (e: IOException) {
            throw IncomingFileException(IncomingTrouble.CANT_READ, e)
        } catch (e: RuntimeException) {
            throw IncomingFileException(IncomingTrouble.CANT_READ, e)
        }
    }

    private fun incoming(path: Path, channel: FileChannel): IncomingFile {
        val name = path.fileName?.toString().orEmpty().ifBlank { PlaceNames.current.book }
        val size = channel.size()
        val head = channel.sample(0)
        val kind = incomingKind(name, null, head) ?: throw IncomingFileException(IncomingTrouble.NOT_A_BOOK)
        // the same way as on Android: what is in it, not where it is, so a moved file keeps its place
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(size.toString().toByteArray())
        digest.update(head)
        digest.update(channel.sample(size / 2))
        digest.update(channel.sample((size - SAMPLE).coerceAtLeast(0)))
        val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }.take(FINGERPRINT_LETTERS)
        val modified = Files.getLastModifiedTime(path).toMillis()
        val entry =
            LocalEntry(path.toString(), named(name, kind), isDirectory = false, size = size, lastModified = modified)
        return IncomingFile(entry, kind, fingerprint)
    }

    /** A title is the name less what is behind its last dot: a name without its kind would lose more than that. */
    private fun named(name: String, kind: LocalBookKind): String {
        val ending = name.substringAfterLast('.', "").lowercase()
        return if (ending in KNOWN_ENDINGS) name else "$name.${kind.name.lowercase()}"
    }

    private fun FileChannel.sample(from: Long): ByteArray {
        val buffer = ByteBuffer.allocate((size() - from).coerceIn(0, SAMPLE.toLong()).toInt())
        while (buffer.hasRemaining()) if (read(buffer, from + buffer.position()) <= 0) break
        return buffer.array().copyOf(buffer.position())
    }
}
