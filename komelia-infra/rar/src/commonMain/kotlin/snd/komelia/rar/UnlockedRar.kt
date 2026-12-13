// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.NonWritableChannelException
import java.nio.channels.SeekableByteChannel
import java.util.zip.CRC32

class WrongRarPasswordException : IOException("This isn't the password of the RAR file")

/**
 * A RAR file protected with a password, as it would be without: for [RarHeaders] and [RarUnpacker], which know nothing
 * of passwords. Its headers are written anew, and what is packed is decrypted as it is read. Nothing goes to a file.
 *
 * Throws a [WrongRarPasswordException] when that is certain. RAR 4 without hidden names has nothing that tells: there
 * a wrong one looks like a damaged file when it is unpacked. Closing it closes [file].
 */
fun unlockRar(file: SeekableByteChannel, password: String): SeekableByteChannel =
    UnlockedRar(file, unlockingPieces(file, password))

/** What the unlocked file is made of, for this file only. */
internal fun unlockingPieces(file: SeekableByteChannel, password: String): List<Piece> {
    val source = Source(file)
    val keys = RarKeys(password)
    val start = source.upTo(0, 8)
    return when (RarHeaders.versionOf(start)) {
        4 -> Rar4Unlocking(source, keys).pieces()
        5 -> Rar5Unlocking(source, keys).pieces()
        else -> throw IOException("Not a RAR file")
    }
}

/** A part of the unlocked file. */
internal sealed interface Piece {
    val size: Long

    class Written(val bytes: ByteArray) : Piece {
        override val size = bytes.size.toLong()
    }

    /** As it is in the file, from [at] on; decrypted when there is a [key]. */
    class Packed(val at: Long, override val size: Long, val key: ByteArray? = null, val iv: ByteArray? = null) : Piece
}

internal fun Source.read(piece: Piece.Packed, from: Long, count: Int): ByteArray {
    if (piece.key == null || piece.iv == null) return bytes(piece.at + from, count)
    // each block needs the one before it, or at the beginning the iv
    val first = from / AES_BLOCK * AES_BLOCK
    val iv = if (first == 0L) piece.iv else bytes(piece.at + first - AES_BLOCK, AES_BLOCK)
    val within = (from - first).toInt()
    val plain = decrypt(piece.key, iv, bytes(piece.at + first, roundedUp(within + count.toLong()).toInt()))
    return plain.copyOfRange(within, within + count)
}

internal fun crc32(bytes: ByteArray, from: Int = 0): Int =
    CRC32().apply { update(bytes, from, bytes.size - from) }.value.toInt()

internal fun roundedUp(size: Long): Long = (size + AES_BLOCK - 1) / AES_BLOCK * AES_BLOCK

internal fun littleEndian(value: Int, bytes: Int) = ByteArray(bytes) { (value shr 8 * it).toByte() }

internal fun joined(vararg parts: ByteArray): ByteArray =
    ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()

internal class UnlockedRar(
    private val file: SeekableByteChannel,
    private val pieces: List<Piece>,
) : SeekableByteChannel {
    private val source = Source(file)
    private val starts = pieces.runningFold(0L) { at, piece -> at + piece.size }
    private var position = 0L

    override fun size(): Long = starts.last()
    override fun position(): Long = position
    override fun position(newPosition: Long) = apply { position = newPosition }
    override fun isOpen(): Boolean = file.isOpen
    override fun close() = file.close()
    override fun write(src: ByteBuffer): Int = throw NonWritableChannelException()
    override fun truncate(size: Long): SeekableByteChannel = throw NonWritableChannelException()

    override fun read(dst: ByteBuffer): Int {
        if (!dst.hasRemaining()) return 0
        if (position >= size()) return -1
        // the last that begins here or before: an empty one begins where the next does
        val found = starts.binarySearch { if (it <= position) -1 else 1 }.let { -it - 2 }
        val piece = pieces[found]
        val from = position - starts[found]
        val count = minOf(dst.remaining().toLong(), piece.size - from, MOST_AT_ONCE).toInt()
        when (piece) {
            is Piece.Written -> dst.put(piece.bytes, from.toInt(), count)
            is Piece.Packed -> dst.put(source.read(piece, from, count))
        }
        position += count
        return count
    }

    private companion object {
        const val MOST_AT_ONCE = 1024 * 1024L
    }
}
