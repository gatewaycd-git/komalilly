// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.IOException

/**
 * Each protected file of RAR 2.9 to 4 has a salt after its name. With hidden names every block after the first has one
 * of its own before it too, and is encrypted itself. See [Rar4Headers] for what a block is made of.
 */
internal class Rar4Unlocking(private val source: Source, private val keys: RarKeys) {
    private var hidesNames = false

    private class Block(val bytes: ByteArray, val end: Long) {
        val type = bytes[2].toInt() and 0xFF
        val flags = bytes.littleEndian().getShort(3).toInt() and 0xFFFF
    }

    fun pieces(): List<Piece> = buildList {
        var at = SIGNATURE.toLong()
        add(Piece.Written(source.bytes(0, SIGNATURE)))
        while (at + BLOCK <= source.size) {
            val block = read(at)
            at = block.end
            when (block.type) {
                MAIN -> {
                    hidesNames = block.flags and HIDES_NAMES != 0
                    add(Piece.Written(written(block.bytes, block.flags and HIDES_NAMES.inv())))
                }

                FILE -> {
                    val packed = packedSize(block)
                    addAll(file(block, packed))
                    at += packed
                }

                END -> {
                    add(Piece.Written(block.bytes))
                    break
                }
                // comments, signatures and what repairs a file: nothing that is needed here
                else -> if (block.flags and HAS_DATA != 0 && block.bytes.size >= BLOCK + 4) at += packedSize(block)
            }
        }
    }

    private fun read(at: Long): Block {
        if (!hidesNames) return source.bytes(at, sizeOf(source.bytes(at, BLOCK))).let { Block(it, at + it.size) }
        val key = keys.rar4(source.bytes(at, SALT))
        val first = decrypt(key.key, key.iv, source.bytes(at + SALT, AES_BLOCK))
        val size = sizeOf(first)
        val whole = roundedUp(size.toLong()).toInt()
        if (at + SALT + whole > source.size) throw WrongRarPasswordException()
        val block = decrypt(key.key, key.iv, source.bytes(at + SALT, whole)).copyOf(size)
        if (block.littleEndian().getShort(0) != crc32(block, from = 2).toShort()) throw WrongRarPasswordException()
        return Block(block, at + SALT + whole)
    }

    private fun sizeOf(start: ByteArray): Int {
        val size = start.littleEndian().getShort(5).toInt() and 0xFFFF
        if (size >= BLOCK) return size
        throw if (hidesNames) WrongRarPasswordException() else IOException("A header in this RAR file is broken")
    }

    private fun packedSize(block: Block): Long {
        val it = block.bytes.littleEndian()
        val isLarge = (block.type == FILE || block.type == SERVICE) && block.flags and LARGE != 0
        if (block.bytes.size < if (isLarge) 40 else BLOCK + 4) throw IOException("A header in this RAR file is broken")
        val size = (it.getInt(7).toLong() and 0xFFFFFFFFL) or (if (isLarge) it.getInt(32).toLong() shl 32 else 0)
        if (size !in 0..source.size - block.end) throw IOException("This RAR file is cut off")
        return size
    }

    private fun file(block: Block, packed: Long): List<Piece> {
        val isSalted = block.flags and SALTED != 0
        if (block.flags and PROTECTED == 0) return listOf(Piece.Written(block.bytes), Piece.Packed(block.end, packed))
        if (!isSalted) throw IOException("The way this RAR file is protected is too old")

        val it = block.bytes.littleEndian()
        val isLarge = block.flags and LARGE != 0
        val saltAt = (if (isLarge) 40 else 32) + (it.getShort(26).toInt() and 0xFFFF)
        if (saltAt + SALT > block.bytes.size) throw IOException("A header in this RAR file is broken")
        val key = keys.rar4(block.bytes.copyOfRange(saltAt, saltAt + SALT))
        val bytes = block.bytes.copyOfRange(0, saltAt) + block.bytes.copyOfRange(saltAt + SALT, block.bytes.size)

        // it was filled up to whole blocks, which a file that isn't packed at all would end with
        val unpacked = (it.getInt(11).toLong() and 0xFFFFFFFFL) or (if (isLarge) it.getInt(36).toLong() shl 32 else 0)
        val size = if (block.bytes[25] == STORED && unpacked in 0..packed) unpacked else packed
        bytes.littleEndian().putInt(7, size.toInt()).apply { if (isLarge) putInt(32, (size shr 32).toInt()) }
        val flags = block.flags and (PROTECTED or SALTED).inv()
        return listOf(Piece.Written(written(bytes, flags)), Piece.Packed(block.end, size, key.key, key.iv))
    }

    /** The header with other flags, its size and its checksum put right. */
    private fun written(bytes: ByteArray, flags: Int): ByteArray {
        val new = bytes.copyOf()
        new.littleEndian().putShort(3, flags.toShort()).putShort(5, new.size.toShort())
        new.littleEndian().putShort(0, crc32(new, from = 2).toShort())
        return new
    }

    private companion object {
        const val SIGNATURE = 7
        const val BLOCK = 7
        const val SALT = 8
        const val MAIN = 0x73
        const val FILE = 0x74
        const val SERVICE = 0x7A
        const val END = 0x7B
        const val HIDES_NAMES = 0x0080
        const val PROTECTED = 0x0004
        const val SALTED = 0x0400
        const val LARGE = 0x0100
        const val HAS_DATA = 0x8000
        const val STORED: Byte = 0x30
    }
}
