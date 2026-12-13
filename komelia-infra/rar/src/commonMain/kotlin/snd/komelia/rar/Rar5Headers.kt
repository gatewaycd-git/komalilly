// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.IOException

/** RAR 5 to 7: a checksum (4 bytes), the header's size, and the header, with numbers of 7 bits a byte. */
internal class Rar5Headers(private val source: Source) {
    private var isSolid = false
    private var start = 0L
    private var isAnyPacked = false
    private val corrections = mutableMapOf<Long, ByteArray>()
    private var isPart = false
    private val entries = mutableListOf<RarEntry>()
    private var index = 0

    fun read(start: Long): RarHeaders {
        var at = start
        while (at + 4 < source.size) {
            val size = Numbers(source.upTo(at + 4, 4))
            val headerSize = size.next()
            if (headerSize !in 2..MAX_HEADER) throw IOException("A header in this RAR file is broken")
            val headerAt = at + 4 + size.at
            val header = Numbers(source.bytes(headerAt, headerSize.toInt()))
            val type = header.next()
            val flags = header.next()
            val extra = if (flags and 1 != 0L) header.next() else 0
            val data = if (flags and 2 != 0L) header.next() else 0
            if (data < 0 || extra !in 0..headerSize) throw IOException("A header in this RAR file is broken")
            when (type) {
                MAIN -> header.next().let { isSolid = it and 4 != 0L; isPart = it and 1 != 0L }
                    .also { this.start = headerAt + headerSize }
                FILE -> {
                    val howAt = file(header, extra.toInt(), place = at until headerAt + headerSize + data)
                    correct(source.bytes(at, 4 + size.at + headerSize.toInt()), at, 4 + size.at + howAt)
                }
                ENCRYPTION -> return found(hidesNames = true)
                END -> return found(hidesNames = false)
            }
            at = headerAt + headerSize + data
        }
        return found(hidesNames = false)
    }

    private fun found(hidesNames: Boolean) =
        RarHeaders(version = 5, isSolid, hidesNames, isPart, entries.toList(), start, corrections)

    /**
     * A file that goes on from those before it, when none of those is packed: there is nothing to go on from, and
     * libarchive refuses it. So it gets a header that doesn't say so.
     */
    private fun correct(header: ByteArray, at: Long, howAt: Int) {
        val how = header[howAt].toInt()
        val method = Numbers(header.copyOfRange(howAt, header.size)).next() shr 7 and 7
        if (how and GOES_ON != 0 && !isAnyPacked) {
            header[howAt] = (how and GOES_ON.inv()).toByte()
            littleEndian(crc32(header, from = 4), 4).copyInto(header)
            corrections[at] = header
        }
        if (method != 0L) isAnyPacked = true
    }

    /** Where in the header it says how the file is packed. */
    private fun file(header: Numbers, extra: Int, place: LongRange): Int {
        val flags = header.next()
        val size = header.next()
        header.next() // attributes
        if (flags and 2 != 0L) header.skip(4) // when it was changed
        val checksum = if (flags and 4 != 0L) header.bytes(4).littleEndian().getInt(0) else null
        val howAt = header.at
        header.next()
        header.next() // the system it was packed on
        val name = header.text(header.next())
        if (flags and 1 == 0L) entries += RarEntry(index, name, size, isEncrypted(header.last(extra)), place, checksum)
        index++
        return howAt
    }

    /** Records of a size, a type and what belongs to it; type 1 says how the file is encrypted. */
    private fun isEncrypted(records: Numbers): Boolean {
        while (!records.isAtEnd) {
            val size = records.next()
            val from = records.at
            if (records.isAtEnd || size <= 0) return false
            if (records.next() == 1L) return true
            records.skip(size - (records.at - from))
        }
        return false
    }

    private companion object {
        const val MAX_HEADER = 2L * 1024 * 1024
        const val MAIN = 1L
        const val FILE = 2L
        const val ENCRYPTION = 4L
        const val END = 5L
        const val GOES_ON = 0x40
    }
}

/** Reads a header's numbers: 7 bits a byte, the lowest first, and the top bit when there are more. */
internal class Numbers(private val bytes: ByteArray) {
    var at = 0
        private set
    val isAtEnd get() = at >= bytes.size
    val left get() = bytes.size - at

    fun next(): Long {
        var value = 0L
        for (shift in 0..63 step 7) {
            if (isAtEnd) break
            val byte = bytes[at++].toLong()
            value = value or (byte and 0x7F shl shift)
            if (byte and 0x80 == 0L) return value
        }
        throw IOException("A header in this RAR file is broken")
    }

    fun skip(count: Long) {
        if (count !in 0L..bytes.size - at) throw IOException("A header in this RAR file is broken")
        at += count.toInt()
    }

    fun text(size: Long): String {
        val from = at
        skip(size)
        return bytes.decodeToString(from, at)
    }

    fun bytes(count: Int): ByteArray {
        val from = at
        skip(count.toLong())
        return bytes.copyOfRange(from, at)
    }

    fun last(count: Int) = Numbers(bytes.copyOfRange(maxOf(at, bytes.size - count), bytes.size))
}
