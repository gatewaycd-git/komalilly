// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel

/** A file in a RAR archive. [index] is its place in what [RarUnpacker] goes through: with RAR 5 folders count too. */
data class RarEntry(
    val index: Int,
    val name: String,
    val size: Long,
    val isEncrypted: Boolean,
    /** Where it is in the RAR file, its header included. */
    val place: LongRange = LongRange.EMPTY,
    /** Of its contents, when the file says it. */
    val checksum: Int? = null,
)

/** Why a RAR file can't be unpacked, though nothing is wrong with it. */
enum class RarTrouble { NEEDS_PASSWORD, IS_A_PART }

/**
 * What a RAR file says about itself, without unpacking any of it. Headers are never compressed, so this is quick for
 * every kind, also for a solid one, where the library that unpacks has to unpack everything to get past a file.
 */
data class RarHeaders(
    /** 4 (also for RAR 2 and 3) or 5 (also for RAR 6 and 7). */
    val version: Int,
    /** Its files were packed as one stream: one can only be unpacked after all before it. */
    val isSolid: Boolean,
    /** Not even the names can be read without the password: [entries] is empty. */
    val hidesNames: Boolean,
    /** One part of an archive in several files. */
    val isPart: Boolean,
    val entries: List<RarEntry>,
    /** Where the first header after the one of the archive itself begins. */
    val start: Long = 0,
    /** Headers to put in place of those that libarchive can't read: where they are, and of the same size. */
    internal val corrections: Map<Long, ByteArray> = emptyMap(),
) {
    /** Null: it can be unpacked, as far as can be seen without doing it. */
    val trouble: RarTrouble? = when {
        hidesNames || entries.any { it.isEncrypted } -> RarTrouble.NEEDS_PASSWORD
        isPart -> RarTrouble.IS_A_PART
        else -> null
    }

    companion object {
        private val SIGNATURE = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07)
        private const val SIGNATURE_4 = 7
        private const val SIGNATURE_5 = 8

        /** 4 or 5, or null: [start] (8 bytes of it) isn't that of a RAR file, whatever the file is called. */
        fun versionOf(start: ByteArray): Int? = when {
            start.size < SIGNATURE_5 || !start.copyOf(SIGNATURE.size).contentEquals(SIGNATURE) -> null
            start[6] == 0.toByte() -> 4
            start[6] == 1.toByte() && start[7] == 0.toByte() -> 5
            else -> null
        }

        /** Throws an [IOException] when it isn't a RAR file, or ends in the middle of a header. */
        fun read(file: SeekableByteChannel): RarHeaders {
            val source = Source(file)
            val version = versionOf(source.bytes(0, minOf(SIGNATURE_5.toLong(), file.size()).toInt()))
            return when (version) {
                4 -> Rar4Headers(source).read(SIGNATURE_4.toLong())
                5 -> Rar5Headers(source).read(SIGNATURE_5.toLong())
                else -> throw IOException("Not a RAR file")
            }
        }
    }
}

/** Reads pieces of the file. Headers are small and lie far apart, with the packed files between them. */
internal class Source(private val file: SeekableByteChannel) {
    val size = file.size()

    fun bytes(at: Long, count: Int): ByteArray {
        if (at < 0 || count < 0 || at + count > size) throw IOException("This RAR file is cut off")
        val into = ByteBuffer.allocate(count)
        file.position(at)
        while (into.hasRemaining()) if (file.read(into) < 0) throw IOException("This RAR file is cut off")
        return into.array()
    }

    /** As many as there are, but not more than [count]. */
    fun upTo(at: Long, count: Int): ByteArray = bytes(at, minOf(count.toLong(), size - at).toInt())
}

internal fun ByteArray.littleEndian(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
