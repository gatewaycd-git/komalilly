// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

import snd.komelia.offline.local.PlaceNames
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.local.LocalEntry
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

private val logger = KotlinLogging.logger { }

/**
 * Files other apps give to be opened. They are read where they are when the other app lets any place in them be read;
 * a file that only comes as a stream from beginning to end is copied to the app's cache first.
 */
class IncomingFiles(private val context: Context) {
    private val copies = File(context.cacheDir, "opened-files")

    suspend fun read(uri: Uri, mediaType: String?): IncomingFile = withContext(Dispatchers.IO) {
        try {
            val about = about(uri)
            readInPlace(uri, about, mediaType) ?: readCopy(uri, about, mediaType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IncomingFileException) {
            throw e
        } catch (e: SecurityException) {
            throw IncomingFileException(IncomingTrouble.NO_ACCESS, e)
        } catch (e: FileNotFoundException) {
            throw IncomingFileException(IncomingTrouble.GONE, e)
        } catch (e: IOException) {
            val trouble = if (e.isNoSpace()) IncomingTrouble.NO_SPACE else IncomingTrouble.CANT_READ
            throw IncomingFileException(trouble, e)
        } catch (e: RuntimeException) {
            // whatever goes wrong in the other app comes back as one of these
            throw IncomingFileException(IncomingTrouble.CANT_READ, e)
        }
    }

    /** The reader was left: the copy made of the file, if one was, isn't needed any more. */
    suspend fun release(file: IncomingFile) = withContext(Dispatchers.IO) {
        lock.withLock {
            inUse.remove(file.file.key)
            deleteUnused()
        }
    }

    private class About(val name: String, val size: Long?, val modified: Long)

    private fun about(uri: Uri): About {
        val fallback = uri.lastPathSegment.orEmpty().substringAfterLast('/').substringAfterLast(':')
        val told = try {
            context.contentResolver.query(uri, null, null, null, null)
                ?.use { if (it.moveToFirst()) it.about() else null }
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            // it needn't answer this to give the file
            logger.warn(e) { "The other app doesn't say what the file is called" }
            null
        }
        val name = told?.name?.ifBlank { null } ?: fallback.ifBlank { PlaceNames.current.book }
        // some give a whole path for a name
        return About(name.substringAfterLast('/'), told?.size, told?.modified ?: 0)
    }

    private fun Cursor.about(): About {
        val name = getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val size = getColumnIndex(OpenableColumns.SIZE)
        val modified = getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        return About(
            name = if (name < 0) "" else getString(name).orEmpty(),
            size = if (size < 0 || isNull(size)) null else getLong(size),
            modified = if (modified < 0 || isNull(modified)) 0 else getLong(modified),
        )
    }

    private fun readInPlace(uri: Uri, about: About, mediaType: String?): IncomingFile? {
        val descriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: FileNotFoundException) {
            // also what is said of a part of a bigger file; then there is a stream
            logger.warn(e) { "The file can't be read where it is" }
            null
        } ?: return null
        return descriptor.use {
            if (!it.canBeReadAnywhere()) return null
            FileInputStream(it.fileDescriptor).channel.use { channel ->
                incoming(uri.toString(), about.name, about.modified, mediaType, channel)
            }
        }
    }

    private fun ParcelFileDescriptor.canBeReadAnywhere(): Boolean = try {
        // a pipe has no places to go to
        Os.lseek(fileDescriptor, 0, OsConstants.SEEK_SET)
        true
    } catch (_: ErrnoException) {
        false
    }

    private fun incoming(
        key: String,
        name: String,
        modified: Long,
        mediaType: String?,
        channel: FileChannel,
    ): IncomingFile {
        val size = channel.size()
        val head = channel.read(0)
        val kind = incomingKind(name, mediaType, head) ?: throw IncomingFileException(IncomingTrouble.NOT_A_BOOK)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(size.toString().toByteArray())
        digest.update(head)
        digest.update(channel.read(size / 2))
        digest.update(channel.read((size - SAMPLE).coerceAtLeast(0)))
        val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }.take(FINGERPRINT_LETTERS)
        val entry = LocalEntry(key, named(name, kind), isDirectory = false, size = size, lastModified = modified)
        return IncomingFile(entry, kind, fingerprint)
    }

    /** A title is the name less what is behind its last dot: a name without its kind would lose more than that. */
    private fun named(name: String, kind: LocalBookKind): String {
        val ending = name.substringAfterLast('.', "").lowercase()
        return if (ending in KNOWN_ENDINGS) name else "$name.${kind.name.lowercase()}"
    }

    /** A sample of what is there at [from]. */
    private fun FileChannel.read(from: Long): ByteArray {
        val buffer = ByteBuffer.allocate((size() - from).coerceIn(0, SAMPLE.toLong()).toInt())
        while (buffer.hasRemaining()) if (read(buffer, from + buffer.position()) <= 0) break
        return buffer.array().copyOf(buffer.position())
    }

    private suspend fun readCopy(uri: Uri, about: About, mediaType: String?): IncomingFile {
        val copy = lock.withLock {
            deleteUnused()
            copies.mkdirs()
            File.createTempFile("file", null, copies).also { inUse.add(it.path) }
        }
        var isGood = false
        try {
            // a little is left for the rest of the device
            if (about.size != null && about.size > copies.usableSpace - SPACE_LEFT)
                throw IncomingFileException(IncomingTrouble.NO_SPACE)
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IncomingFileException(IncomingTrouble.GONE)
            stream.use { it.copyInto(copy) }
            val incoming = FileInputStream(copy).channel.use {
                incoming(copy.path, about.name, about.modified, mediaType, it)
            }
            isGood = true
            return incoming
        } finally {
            if (!isGood) {
                inUse.remove(copy.path)
                copy.delete()
            }
        }
    }

    private suspend fun InputStream.copyInto(copy: File) {
        val buffer = ByteArray(SAMPLE)
        copy.outputStream().use { out ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
            }
        }
    }

    /** Only ever what this class put into the app's own cache. */
    private fun deleteUnused() {
        copies.listFiles()?.filter { it.isFile && it.path !in inUse }?.forEach { it.delete() }
    }

    private fun Throwable.isNoSpace(): Boolean =
        generateSequence(this) { it.cause }.take(MOST_CAUSES)
            .any { it is ErrnoException && (it.errno == OsConstants.ENOSPC || it.errno == OsConstants.EDQUOT) }

    private companion object {
        const val SAMPLE = 64 * 1024
        const val FINGERPRINT_LETTERS = 32
        const val SPACE_LEFT = 50L * 1024 * 1024
        const val MOST_CAUSES = 10
        val KNOWN_ENDINGS = setOf("cbz", "zip", "cbr", "rar", "pdf", "epub")

        val lock = Mutex()
        val inUse: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
