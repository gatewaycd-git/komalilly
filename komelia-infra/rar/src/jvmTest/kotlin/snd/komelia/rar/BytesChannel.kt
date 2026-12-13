// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/** A file that is only there in memory, for the tests that try thousands of damaged ones. */
internal class BytesChannel(private val bytes: ByteArray) : SeekableByteChannel {
    private var at = 0L
    private var open = true

    override fun read(into: ByteBuffer): Int {
        if (at >= bytes.size) return -1
        val count = minOf(into.remaining().toLong(), bytes.size - at).toInt()
        into.put(bytes, at.toInt(), count)
        at += count
        return count
    }

    override fun position(): Long = at
    override fun position(to: Long): SeekableByteChannel = apply { at = to }
    override fun size(): Long = bytes.size.toLong()
    override fun isOpen(): Boolean = open
    override fun close() = run { open = false }
    override fun write(from: ByteBuffer): Int = throw UnsupportedOperationException()
    override fun truncate(size: Long): SeekableByteChannel = throw UnsupportedOperationException()
}
