// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.ByteArrayOutputStream
import java.io.IOException

/** RAR 1.5 to 4: blocks of a checksum (2 bytes), a type (1), flags (2), its size (2) and, with some, packed data. */
internal class Rar4Headers(private val source: Source) {
    private var isSolid = false
    private var start = 0L
    private var isPart = false
    private val entries = mutableListOf<RarEntry>()
    private var index = 0

    fun read(start: Long): RarHeaders {
        var at = start
        while (at + BLOCK <= source.size) {
            val block = source.bytes(at, BLOCK).littleEndian()
            val type = block.get(2).toInt() and 0xFF
            val flags = block.getShort(3).toInt() and 0xFFFF
            val size = block.getShort(5).toInt() and 0xFFFF
            if (size < BLOCK) throw IOException("A header in this RAR file is broken")
            if (type == END) break
            if (type == MAIN) {
                isSolid = flags and 0x0008 != 0
                isPart = flags and 0x0001 != 0
                this.start = at + size
                if (flags and 0x0080 != 0) return found(hidesNames = true)
            }
            at += size + if (type == FILE) file(at, source.bytes(at, size), flags) else dataAfter(at, size, flags)
        }
        return found(hidesNames = false)
    }

    private fun found(hidesNames: Boolean) =
        RarHeaders(version = 4, isSolid, hidesNames, isPart, entries.toList(), start)

    private fun dataAfter(at: Long, size: Int, flags: Int): Long =
        if (flags and 0x8000 == 0 || size < BLOCK + 4) 0
        else source.bytes(at + BLOCK, 4).littleEndian().getInt(0).toLong() and 0xFFFFFFFFL

    /** Keeps the file that [header] is about; how many bytes its packed data takes. */
    private fun file(at: Long, header: ByteArray, flags: Int): Long {
        val large = flags and 0x0100 != 0
        val nameAt = if (large) 40 else 32
        if (header.size < nameAt) throw IOException("A header in this RAR file is broken")
        val it = header.littleEndian()
        val high = { at: Int -> if (large) it.getInt(at).toLong() shl 32 else 0L }
        val packed = (it.getInt(7).toLong() and 0xFFFFFFFFL) or high(32)
        val unpacked = (it.getInt(11).toLong() and 0xFFFFFFFFL) or high(36)
        val nameSize = it.getShort(26).toInt() and 0xFFFF
        if (packed < 0 || nameAt + nameSize > header.size) throw IOException("A header in this RAR file is broken")

        val isFolder = flags and 0x00E0 == 0x00E0
        if (isFolder && packed == 0L) return 0 // unarr goes past these by itself
        if (!isFolder) {
            val name = header.copyOfRange(nameAt, nameAt + nameSize)
            entries += RarEntry(
                index = index,
                name = nameOf(name, flags and 0x0200 != 0),
                size = unpacked,
                isEncrypted = flags and 0x0004 != 0,
                place = at until at + header.size + packed,
                checksum = it.getInt(16),
            )
        }
        index++
        return packed
    }

    /**
     * A name that isn't plain Latin is there twice: simplified, a 0, and then in full as UTF-16, shortened by going by
     * the simplified one. Without the second it is UTF-8 when it can be.
     */
    private fun nameOf(bytes: ByteArray, isUnicode: Boolean): String {
        val end = bytes.indexOf(0)
        val name = when {
            !isUnicode || end < 0 -> bytes.decodeToString()
            else -> String(expand(bytes, end), Charsets.UTF_16LE)
        }
        return name.replace('\\', '/')
    }

    private fun expand(bytes: ByteArray, plainSize: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var at = plainSize + 1
        val next = { if (at < bytes.size) bytes[at++].toInt() and 0xFF else 0 }
        val plain = { if (out.size() / 2 < plainSize) bytes[out.size() / 2].toInt() and 0xFF else 0 }
        val put = { low: Int, high: Int -> out.write(low); out.write(high) }
        val high = next()
        while (at < bytes.size) {
            val kinds = next()
            for (shift in 6 downTo 0 step 2) {
                if (at >= bytes.size) break
                when (kinds shr shift and 3) {
                    0 -> put(next(), 0)
                    1 -> put(next(), high)
                    2 -> { val low = next(); put(low, next()) }
                    else -> {
                        val count = next()
                        val shifted = if (count and 0x80 != 0) next() else null
                        repeat((count and 0x7F) + 2) {
                            if (shifted == null) put(plain(), 0) else put(plain() + shifted and 0xFF, high)
                        }
                    }
                }
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val BLOCK = 7
        const val MAIN = 0x73
        const val FILE = 0x74
        const val END = 0x7B
    }
}
