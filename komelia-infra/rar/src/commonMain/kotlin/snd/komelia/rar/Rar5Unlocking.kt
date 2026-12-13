// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * A protected file of RAR 5 to 7 has a record that says how. With hidden names there is one for the whole archive, and
 * each header after it is encrypted too, with its iv before it. See [Rar5Headers] for what a header is made of.
 */
internal class Rar5Unlocking(private val source: Source, private val keys: RarKeys) {
    private var headerKey: ByteArray? = null
    private var isAnyProtected = false
    private var isAnyUnlocked = false

    private class Header(val bytes: ByteArray, val end: Long)
    private class Protection(val key: ByteArray, val iv: ByteArray, val hasOwnChecksums: Boolean)

    fun pieces(): List<Piece> = buildList {
        var at = SIGNATURE.toLong()
        add(Piece.Written(source.bytes(0, SIGNATURE)))
        while (at + 4 < source.size) {
            val header = read(at)
            val fields = Numbers(header.bytes)
            val type = fields.next()
            val flags = fields.next()
            val extra = if (flags and HAS_EXTRA != 0L) fields.next() else 0
            val data = if (flags and HAS_DATA != 0L) fields.next() else 0
            if (extra !in 0..header.bytes.size) throw IOException("A header in this RAR file is broken")
            if (data !in 0..source.size - header.end) throw IOException("This RAR file is cut off")
            when (type) {
                MAIN -> add(Piece.Written(written(header.bytes)))
                FILE -> addAll(file(header, flags, extra.toInt(), data, fields))
                ENCRYPTION -> headerKey = keyOfHeaders(fields)
                END -> {
                    add(Piece.Written(written(header.bytes)))
                    break
                }
            }
            at = header.end + data
        }
        if (isAnyProtected && !isAnyUnlocked) throw WrongRarPasswordException()
    }

    private fun read(at: Long): Header {
        val key = headerKey ?: return read(at) { from, count -> source.bytes(at + from, count) }
        val iv = source.bytes(at, AES_BLOCK)
        val start = at + AES_BLOCK
        val plain = read(start) { from, count ->
            val all = decrypt(key, iv, source.bytes(start, roundedUp(from + count.toLong()).toInt()))
            all.copyOfRange(from, from + count)
        }
        return Header(plain.bytes, start + roundedUp(plain.end - start))
    }

    private fun read(start: Long, bytes: (from: Int, count: Int) -> ByteArray): Header {
        val size = Numbers(bytes(4, minOf(4L, source.size - start - 4).toInt()))
        val count = size.next()
        if (count !in 2..MOST) throw IOException("A header in this RAR file is broken")
        val from = 4 + size.at
        return Header(bytes(from, count.toInt()), start + from + count)
    }

    private fun keyOfHeaders(fields: Numbers): ByteArray {
        if (fields.next() != 0L) throw IOException("The way this RAR file is protected is too new")
        val hasCheck = fields.next() and 1L != 0L
        val turns = turns(fields)
        val key = keys.rar5(fields.bytes(SALT), turns)
        if (hasCheck && !fields.bytes(RarKeys.CHECK).contentEquals(key.check)) throw WrongRarPasswordException()
        return key.key
    }

    private fun turns(fields: Numbers): Int {
        val log2 = fields.bytes(1)[0].toInt()
        if (log2 !in 0..RarKeys.MOST_TURNS_LOG2) throw IOException("A header in this RAR file is broken")
        return log2
    }

    private fun file(header: Header, flags: Long, extra: Int, data: Long, fields: Numbers): List<Piece> {
        val asItIs = { listOf(Piece.Written(written(header.bytes)), Piece.Packed(header.end, data)) }
        val records = records(fields.last(extra))
        val how = records.firstOrNull { it.first == PROTECTION } ?: return asItIs()
        isAnyProtected = true
        // another password than the others: it stays as it is, and can't be unpacked
        val protection = protection(Numbers(how.second)) ?: return asItIs()
        isAnyUnlocked = true

        val body = Body(header.bytes.copyOfRange(fields.at, header.bytes.size - extra))
        // it was filled up to whole AES blocks, and libarchive would take the rest for more of it
        val size = body.sizeOfStored?.takeIf { it in 0..data }
            ?: packedSize(Piece.Packed(header.end, data, protection.key, protection.iv))
        val left = records.filterNot { it.first == PROTECTION || protection.hasOwnChecksums && it.first == HASH }
        val newExtra = joined(*left.map { number(1L + it.second.size) + number(it.first) + it.second }.toTypedArray())
        val new = joined(
            number(FILE),
            number(if (newExtra.isEmpty()) flags and HAS_EXTRA.inv() else flags),
            if (newExtra.isEmpty()) ByteArray(0) else number(newExtra.size.toLong()),
            if (flags and HAS_DATA != 0L) number(size) else ByteArray(0),
            if (protection.hasOwnChecksums) body.withoutChecksum() else body.bytes,
            newExtra,
        )
        return listOf(Piece.Written(written(new)), Piece.Packed(header.end, size, protection.key, protection.iv))
    }

    /** What is packed comes in blocks that say how long they are: where the last one ends. */
    private fun packedSize(whole: Piece.Packed): Long {
        var at = 0L
        while (at + BLOCK_START <= whole.size) {
            val start = source.read(whole, at, BLOCK_START)
            val flags = start[0].toInt()
            val sizeBytes = (flags shr 3 and 3) + 1
            if (sizeBytes > 3) return whole.size // damaged, as unpacking it will show
            val size = (0 until sizeBytes).sumOf { (start[2 + it].toInt() and 0xFF) shl 8 * it }
            at += 2 + sizeBytes + size
            if (flags and LAST_BLOCK != 0) return minOf(at, whole.size)
        }
        return whole.size
    }

    /** The part of a file's header that is about the file itself. */
    private inner class Body(val bytes: ByteArray) {
        private val fields = Numbers(bytes)
        private val flags = fields.next()
        private val afterFlags = fields.at
        private val unpacked = fields.next()
        private val checksumAt: Int
        private val isStored: Boolean

        init {
            fields.next() // attributes
            if (flags and HAS_TIME != 0L) fields.skip(4)
            checksumAt = fields.at
            if (flags and HAS_CHECKSUM != 0L) fields.skip(4)
            isStored = fields.next() shr 7 and 7L == 0L
        }

        /** Null: it is packed, so its size says nothing of how much there is in the RAR file. */
        val sizeOfStored: Long? = unpacked.takeIf { isStored && flags and SIZE_NOT_KNOWN == 0L }

        /** The checksum of a protected file can be made with its key, which isn't the one of its contents. */
        fun withoutChecksum(): ByteArray = if (flags and HAS_CHECKSUM == 0L) bytes else joined(
            number(flags and HAS_CHECKSUM.inv()),
            bytes.copyOfRange(afterFlags, checksumAt),
            bytes.copyOfRange(checksumAt + 4, bytes.size),
        )
    }

    /** Null: not with this password. */
    private fun protection(fields: Numbers): Protection? {
        if (fields.next() != 0L) throw IOException("The way this RAR file is protected is too new")
        val flags = fields.next()
        val turns = turns(fields)
        val key = keys.rar5(fields.bytes(SALT), turns)
        val iv = fields.bytes(AES_BLOCK)
        if (flags and 1L != 0L && !fields.bytes(RarKeys.CHECK).contentEquals(key.check)) return null
        return Protection(key.key, iv, hasOwnChecksums = flags and 2L != 0L)
    }

    /** What follows a header: (type, what belongs to it). */
    private fun records(from: Numbers): List<Pair<Long, ByteArray>> = buildList {
        while (!from.isAtEnd) {
            val size = from.next()
            if (size <= 0 || size > from.left) break
            val record = Numbers(from.bytes(size.toInt()))
            add(record.next() to record.bytes(record.left))
        }
    }

    /** A header as it is in a file: its checksum, its size and itself. */
    private fun written(header: ByteArray): ByteArray {
        val whole = number(header.size.toLong()) + header
        return littleEndian(crc32(whole), 4) + whole
    }

    private fun number(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var left = value
        do {
            val more = left ushr 7 != 0L
            out.write((left and 0x7F).toInt() or if (more) 0x80 else 0)
            left = left ushr 7
        } while (left != 0L)
        return out.toByteArray()
    }

    private companion object {
        const val SIGNATURE = 8
        const val MOST = 2L * 1024 * 1024
        const val SALT = 16
        const val MAIN = 1L
        const val FILE = 2L
        const val ENCRYPTION = 4L
        const val END = 5L
        const val HAS_EXTRA = 1L
        const val HAS_DATA = 2L
        const val HAS_TIME = 2L
        const val HAS_CHECKSUM = 4L
        const val SIZE_NOT_KNOWN = 8L
        const val PROTECTION = 1L
        const val HASH = 2L
        const val BLOCK_START = 5 // at most
        const val LAST_BLOCK = 0x40
    }
}
