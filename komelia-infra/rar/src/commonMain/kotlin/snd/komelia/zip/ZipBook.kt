// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.zip

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.archivers.zip.ZipMethod
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.deflate64.Deflate64CompressorInputStream
import snd.komelia.rar.fingerprint
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.charset.CharacterCodingException
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

enum class ZipTrouble {
    NEEDS_PASSWORD,

    /** A ZIP whose files are packed in a way the app doesn't know, or a 7z or TAR file. */
    OTHER_PACKING,
}

/** It isn't damaged, but can't be read. */
class UnreadableZipException(val trouble: ZipTrouble) : IOException(
    when (trouble) {
        ZipTrouble.NEEDS_PASSWORD -> "This CBZ is protected with a password"
        ZipTrouble.OTHER_PACKING -> "This file is packed in a way the app can't unpack"
    }
)

data class ZipBookEntry(val name: String, val size: Long)

/**
 * A comic or an EPUB in a ZIP file. [open] gives the file anew each time, at its beginning; what it gives is closed
 * here. One that is protected is read with the password of it that is among [passwords].
 */
class ZipBook(private val passwords: List<String> = emptyList(), private val open: () -> SeekableByteChannel) {

    /** Its files, which can be read; an [UnreadableZipException] when they can't. */
    fun entries(): List<ZipBookEntry> = use { zip ->
        val files = filesIn(zip)
        val locked = files.filter { it.isLocked }
        if (locked.isNotEmpty() && passwordOf(zip, locked) == null) {
            throw UnreadableZipException(ZipTrouble.NEEDS_PASSWORD)
        }
        if (files.isNotEmpty() && files.none { it.canBeUnpacked }) {
            throw UnreadableZipException(ZipTrouble.OTHER_PACKING)
        }
        files.map { ZipBookEntry(it.name, it.entry.size.coerceAtLeast(0)) }
    }

    /** Whether [password] opens it; also when it has none. Throws an [IOException] when the file can't be read. */
    fun opensWith(password: String): Boolean = use { zip ->
        val locked = filesIn(zip).filter { it.isLocked }
        locked.isEmpty() || opens(zip, locked, password)
    }

    /** Null when there is no such file. */
    fun read(name: String): ByteArray? = use { zip ->
        val files = filesIn(zip)
        find(files, name)?.let { contentsOf(zip, it, files) }
    }

    /** Several at once; those that don't exist, or are packed in a way the app doesn't know, are left out. */
    fun readAll(names: Set<String>): Map<String, ByteArray> = use { zip ->
        val files = filesIn(zip)
        names.mapNotNull { name ->
            find(files, name)?.takeIf { it.canBeUnpacked }?.let { name to contentsOf(zip, it, files) }
        }.toMap()
    }

    /** The second way: as names that aren't UTF-8 were noted by earlier versions, and are by Komga. */
    private fun find(files: List<File>, name: String): File? =
        files.firstOrNull { it.name == name } ?: files.firstOrNull { it.entry.name == name }

    private fun contentsOf(zip: ZipFile, file: File, files: List<File>): ByteArray {
        if (!file.canBeUnpacked) throw UnreadableZipException(ZipTrouble.OTHER_PACKING)
        if (!file.isLocked) return zip.getInputStream(file.entry).use { it.readBytes() }
        val password = passwordOf(zip, files.filter { it.isLocked })
            ?: throw UnreadableZipException(ZipTrouble.NEEDS_PASSWORD)
        return unlocked(zip, file, password) ?: throw IOException("The file in the protected ZIP is damaged")
    }

    private fun passwordOf(zip: ZipFile, locked: List<File>): String? {
        if (passwords.isEmpty()) return null
        val file = open().use(::fingerprint)
        synchronized(opened) { opened[file] }?.takeIf { it in passwords }?.let { return it }
        val password = passwords.firstOrNull { opens(zip, locked, it) } ?: return null
        synchronized(opened) { opened[file] = password }
        return password
    }

    /** The smallest one with something in it has to come out whole: only that proves the password of an old ZIP. */
    private fun opens(zip: ZipFile, locked: List<File>, password: String): Boolean {
        val file = locked.filter { it.entry.size > 0 && it.canBeUnpacked }.minByOrNull { it.entry.size }
            ?: locked.first()
        return unlocked(zip, file, password) != null
    }

    /** Null when [password] isn't the one, or the file is damaged: an old ZIP doesn't tell these apart. */
    private fun unlocked(zip: ZipFile, file: File, password: String): ByteArray? {
        val packed = zip.getRawInputStream(file.entry)?.use { it.readBytes() }
            ?: throw IOException("The ZIP file is damaged")
        val lock = file.lock ?: OldZipLock
        return bytesOf(password).firstNotNullOfOrNull { bytes ->
            val opened = lock.open(packed, bytes) ?: return@firstNotNullOfOrNull null
            try {
                unpack(opened, file.method).takeIf { !lock.needsChecksum || crc32(it) == file.entry.crc }
            } catch (_: IOException) {
                null
            }
        }
    }

    /** As most programs take it, and as older ones on Windows do. */
    private fun bytesOf(password: String): List<ByteArray> {
        val modern = password.toByteArray()
        val older = password.toByteArray(Charsets.ISO_8859_1)
        return if (modern.contentEquals(older)) listOf(modern) else listOf(modern, older)
    }

    private fun unpack(packed: ByteArray, method: Int): ByteArray {
        val source = ByteArrayInputStream(packed)
        val stream = when (method) {
            ZipMethod.STORED.code -> source
            // the Java unpacker wants one more byte after the end
            ZipMethod.DEFLATED.code ->
                InflaterInputStream(SequenceInputStream(source, ByteArrayInputStream(ByteArray(1))), Inflater(true))

            ZipMethod.ENHANCED_DEFLATED.code -> Deflate64CompressorInputStream(source)
            ZipMethod.BZIP2.code -> BZip2CompressorInputStream(source)
            else -> throw UnreadableZipException(ZipTrouble.OTHER_PACKING)
        }
        return stream.use { it.readBytes() }
    }

    private fun filesIn(zip: ZipFile): List<File> =
        zip.entries.asSequence().filterNot { it.isDirectory }.map { File(it) }.toList()

    private fun <T> use(block: (ZipFile) -> T): T {
        val channel = open()
        val zip = try {
            ZipFile.builder()
                .setSeekableByteChannel(channel)
                .setUseUnicodeExtraFields(true)
                .setIgnoreLocalFileHeader(true)
                .get()
        } catch (e: IOException) {
            channel.close()
            throw if (open().use(::isOtherArchive)) UnreadableZipException(ZipTrouble.OTHER_PACKING) else e
        }
        return zip.use(block)
    }

    private class File(val entry: ZipArchiveEntry) {
        val isLocked = entry.generalPurposeBit.usesEncryption()

        /** Null: not protected, or in the old way. */
        val lock: AesZipLock? = if (isLocked && entry.method == AesZipLock.METHOD) AesZipLock.of(entry) else null
        val method: Int = lock?.method ?: entry.method
        val canBeUnpacked = when {
            isLocked -> !entry.generalPurposeBit.usesStrongEncryption() && method in METHODS_OF_LOCKED
            else -> method in METHODS
        }

        /**
         * Old programs wrote names in their country's own way, without saying which. Read as UTF-8 all their letters
         * become "?", and the pages of two folders get the same name. Taken byte by byte they stay apart.
         */
        val name: String =
            if ('?' !in entry.name && '\uFFFD' !in entry.name || isUtf8(entry.rawName)) entry.name
            else String(entry.rawName, Charsets.ISO_8859_1)
    }

    private companion object {
        const val MOST = 8
        val METHODS_OF_LOCKED =
            listOf(ZipMethod.STORED, ZipMethod.DEFLATED, ZipMethod.ENHANCED_DEFLATED, ZipMethod.BZIP2).map { it.code }
        val METHODS = METHODS_OF_LOCKED + listOf(ZipMethod.UNSHRINKING, ZipMethod.IMPLODING).map { it.code }

        /** The passwords of the last few files: trying all that are known for each page would take time. */
        val opened = object : LinkedHashMap<String, String>(MOST, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > MOST
        }

        val SEVEN_ZIP = byteArrayOf('7'.code.toByte(), 'z'.code.toByte(), 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
        val GZIP = byteArrayOf(0x1F, 0x8B.toByte())
        const val TAR_MARK_AT = 257
        const val TAR_MARK = "ustar"

        fun isOtherArchive(channel: SeekableByteChannel): Boolean = try {
            val start = ByteBuffer.allocate(TAR_MARK_AT + TAR_MARK.length)
            while (start.hasRemaining()) if (channel.read(start) < 0) break
            val bytes = start.array()
            bytes.startsWith(SEVEN_ZIP) || bytes.startsWith(GZIP) ||
                String(bytes, TAR_MARK_AT, TAR_MARK.length, Charsets.ISO_8859_1) == TAR_MARK
        } catch (_: IOException) {
            false
        }

        fun ByteArray.startsWith(mark: ByteArray) = copyOf(mark.size).contentEquals(mark)

        fun isUtf8(bytes: ByteArray?): Boolean = try {
            if (bytes != null) Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
            true
        } catch (_: CharacterCodingException) {
            false
        }
    }
}
