// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

/** A picture of a kind that can't be shown here: trying again won't help. */
open class UnsupportedPictureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** A PDF page that is a scan of a kind that can't be read here (JPEG 2000), and nothing else. */
class UnsupportedScanException(cause: Throwable) :
    UnsupportedPictureException("The page's scan: ${cause.message}", cause)

/** A PDF page that is a scan, and nothing else, which is damaged, or larger than there is memory for. */
class DamagedScanException(cause: Throwable) :
    UnsupportedPictureException("The page's scan can't be read: ${cause.message}", cause)

/**
 * BMP pictures. The picture library (libvips) can't read them, but it can read PPM, which is a few words and then the
 * pixels: here one is made of the other, in memory. It covers what is written today, plain rows of 1, 4, 8, 24 or 32
 * bits a pixel; of the rest (compressed, 16 bits, OS/2) it says that it is not supported.
 */
object BmpPicture {
    private const val FILE_HEADER = 14
    private const val INFO_HEADER = 40
    private const val PLAIN = 0
    private const val BIT_FIELDS = 3
    private const val MAX_BYTES = 512L * 1024 * 1024

    fun isBmp(start: ByteArray): Boolean =
        start.size >= 2 && start[0] == 'B'.code.toByte() && start[1] == 'M'.code.toByte()

    fun toPpm(bmp: ByteArray): ByteArray {
        val shape = Shape.of(bmp)
        val start = "P6\n${shape.width} ${shape.height}\n255\n".encodeToByteArray()
        val ppm = start.copyOf(start.size + shape.width * shape.height * 3)
        val palette = if (shape.bits <= 8) Palette(bmp, shape.headersEnd, shape.bits) else null
        var to = start.size
        for (y in 0 until shape.height) {
            val row = shape.row(y)
            for (x in 0 until shape.width) {
                val colour = palette?.at(row, x) ?: (row + x * (shape.bits / 8))
                // blue, green, red there
                ppm[to++] = bmp[colour + 2]
                ppm[to++] = bmp[colour + 1]
                ppm[to++] = bmp[colour]
            }
        }
        return ppm
    }

    /** What the file's headers say: only made of a picture whose pixels are all there, and of a kind known here. */
    private class Shape(
        val width: Int,
        val height: Int,
        val bits: Int,
        val headersEnd: Int,
        private val topFirst: Boolean,
        private val pixels: Int,
    ) {
        private val rowSize = (width.toLong() * bits + 31) / 32 * 4

        /** Where row [y] from the top begins in the file. */
        fun row(y: Int): Int = pixels + rowSize.toInt() * (if (topFirst) y else height - 1 - y)

        fun isIn(size: Int) = pixels >= FILE_HEADER + INFO_HEADER && pixels + rowSize * height <= size

        companion object {
            fun of(bmp: ByteArray): Shape {
                require(isBmp(bmp) && bmp.size >= FILE_HEADER + INFO_HEADER) { "Not a whole BMP picture" }
                val header = bmp.int(FILE_HEADER)
                if (header < INFO_HEADER) unsupported("an old kind of header, $header bytes")
                val bits = bmp.short(28)
                checkKind(bmp, bits)
                val width = bmp.int(18)
                // a height below 0: the first row is the top one, not the last
                val rows = bmp.int(22)
                val height = if (rows < 0) -rows else rows
                require(width > 0 && height > 0) { "A BMP picture of $width x $height" }
                if (width.toLong() * height * 3 > MAX_BYTES) unsupported("$width x $height is too large")
                return Shape(width, height, bits, FILE_HEADER + header, topFirst = rows < 0, pixels = bmp.int(10))
                    .also { require(it.isIn(bmp.size)) { "This BMP picture is cut off" } }
            }

            private fun checkKind(bmp: ByteArray, bits: Int) {
                if (bits !in listOf(1, 4, 8, 24, 32)) unsupported("$bits bits a pixel")
                val compression = bmp.int(30)
                val masked = compression == BIT_FIELDS && bits == 32 && bmp.hasUsualMasks()
                if (compression != PLAIN && !masked) unsupported("compression $compression")
            }
        }
    }

    /** The colours that pixels of 1, 4 or 8 bits are numbers of. */
    private class Palette(private val bmp: ByteArray, private val from: Int, private val bits: Int) {
        init {
            val told = bmp.int(46)
            val colours = if (told in 1..(1 shl bits)) told else 1 shl bits
            require(from >= 0 && from + colours * 4L <= bmp.size) { "This BMP picture is cut off" }
        }

        private val last = (bmp.size - 4 - from) / 4

        /** Where in the file the colour of pixel [x] is, in the row that begins at [row]. */
        fun at(row: Int, x: Int): Int {
            val bit = x * bits
            val shift = 8 - bits - bit % 8
            val number = (bmp[row + bit / 8].toInt() and 0xFF shr shift) and ((1 shl bits) - 1)
            return from + number.coerceAtMost(last) * 4
        }
    }

    /** Red, green and blue where they are without masks: some programs write them out all the same. */
    private fun ByteArray.hasUsualMasks() = size >= 66 && int(54) == 0xFF0000 && int(58) == 0xFF00 && int(62) == 0xFF

    private fun unsupported(what: String): Nothing = throw UnsupportedPictureException("BMP with $what")

    private fun ByteArray.short(at: Int) = (this[at].toInt() and 0xFF) or (this[at + 1].toInt() and 0xFF shl 8)
    private fun ByteArray.int(at: Int) = short(at) or (short(at + 2) shl 16)
}
