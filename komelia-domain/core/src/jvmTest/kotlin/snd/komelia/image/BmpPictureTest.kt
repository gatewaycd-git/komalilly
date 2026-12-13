// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** BMP pages become PPM, pixel by pixel; Java's own reader says what they should be. */
class BmpPictureTest {
    private val colours = listOf(0xAA1E1E, 0x145A3C, 0x1E3C82, 0xFFFFFF, 0x000000, 0x965A14, 0x010203)

    @Test
    fun `every kind Java writes looks the same after`() {
        val kinds = listOf(
            BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_BYTE_INDEXED,
            BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_BYTE_BINARY,
        )
        // widths that leave 0 to 3 bytes over at the end of each row
        for (kind in kinds) for (width in 1..9) assertSame(bmp(width, 5, kind))
    }

    @Test
    fun `rows from the top down are not turned over`() {
        val fromBelow = bmp(3, 4, BufferedImage.TYPE_3BYTE_BGR)
        val fromTop = fromBelow.copyOf().also { it.putInt(22, -4) }
        val pixels = { ppm: ByteArray -> ppm.takeLast(3 * 4 * 3).chunked(3 * 3) }
        assertEquals(pixels(BmpPicture.toPpm(fromBelow)), pixels(BmpPicture.toPpm(fromTop)).reversed())
    }

    @Test
    fun `32 bits a pixel, plain and with the usual masks`() {
        val plain = with32Bits(compression = 0, masks = null)
        val masked = with32Bits(compression = 3, masks = listOf(0xFF0000, 0xFF00, 0xFF))
        listOf(plain, masked).forEach { assertEquals(listOf(0xAA1E1E, 0x145A3C), pixelsOf(BmpPicture.toPpm(it))) }
    }

    @Test
    fun `what it can't turn into pixels is called not supported`() {
        val usual = bmp(4, 4, BufferedImage.TYPE_3BYTE_BGR)
        val others = mapOf(
            "compressed" to usual.copyOf().also { it.putInt(30, 1) },
            "16 bits" to usual.copyOf().also { it[28] = 16 },
            "an OS/2 header" to usual.copyOf().also { it.putInt(14, 12) },
            "other masks" to with32Bits(compression = 3, masks = listOf(0xFF, 0xFF00, 0xFF0000)),
            "huge" to usual.copyOf().also { it.putInt(18, 1_000_000); it.putInt(22, 1_000_000) },
        )
        others.forEach { (what, bmp) ->
            assertFailsWith<UnsupportedPictureException>(what) { BmpPicture.toPpm(bmp) }
        }
    }

    @Test
    fun `a broken file is an error, never a crash past its end`() {
        val whole = bmp(9, 7, BufferedImage.TYPE_BYTE_INDEXED)
        for (size in 0 until whole.size) {
            assertFailsWith<IllegalArgumentException>("$size bytes") { BmpPicture.toPpm(whole.copyOf(size)) }
        }
        for (at in listOf(10, 14, 18, 22, 46)) for (value in listOf(-1, 0, Int.MIN_VALUE, Int.MAX_VALUE)) {
            val broken = whole.copyOf().also { it.putInt(at, value) }
            val error = runCatching { BmpPicture.toPpm(broken) }.exceptionOrNull()
            val told = error is IllegalArgumentException || error is UnsupportedPictureException
            assertTrue(error == null || told, "$at = $value: $error")
        }
    }

    @Test
    fun `only BMP is taken for BMP`() {
        assertTrue(BmpPicture.isBmp(bmp(1, 1, BufferedImage.TYPE_3BYTE_BGR)))
        listOf("", "B", "P6 1 1", "\u0089PNG", "GIF89a").forEach {
            assertFalse(BmpPicture.isBmp(it.encodeToByteArray()), it)
        }
    }

    private fun bmp(width: Int, height: Int, kind: Int): ByteArray {
        val image = BufferedImage(width, height, kind)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, colours[(x + 2 * y) % colours.size])
        val file = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, "bmp", file), "Java writes no such BMP")
        return file.toByteArray()
    }

    private fun assertSame(bmp: ByteArray) {
        val expected = ImageIO.read(bmp.inputStream())
        val ppm = BmpPicture.toPpm(bmp)
        val start = "P6\n${expected.width} ${expected.height}\n255\n"
        assertEquals(start, ppm.copyOf(start.length).decodeToString())
        assertEquals(start.length + expected.width * expected.height * 3, ppm.size)
        val wanted = (0 until expected.height).flatMap { y ->
            (0 until expected.width).map { x -> expected.colourAt(x, y) }
        }
        assertEquals(wanted, pixelsOf(ppm).takeLast(wanted.size))
    }

    /** Java's getRGB brightens grey pictures (it takes them for linear light): for those the value in the file. */
    private fun BufferedImage.colourAt(x: Int, y: Int): Int =
        if (type == BufferedImage.TYPE_BYTE_GRAY) raster.getSample(x, y, 0) * 0x010101 else getRGB(x, y) and 0xFFFFFF

    private fun pixelsOf(ppm: ByteArray): List<Int> {
        val start = ppm.indices.filter { ppm[it] == '\n'.code.toByte() }[2] + 1
        val value = { byte: Byte -> byte.toInt() and 0xFF }
        return ppm.drop(start).chunked(3).map { (r, g, b) -> (value(r) shl 16) or (value(g) shl 8) or value(b) }
    }

    /** Two pixels beside each other. */
    private fun with32Bits(compression: Int, masks: List<Int>?): ByteArray {
        val start = 54 + (masks?.size ?: 0) * 4
        return ByteArray(start + 8).also {
            it[0] = 'B'.code.toByte(); it[1] = 'M'.code.toByte()
            it.putInt(10, start); it.putInt(14, 40); it.putInt(18, 2); it.putInt(22, 1)
            it[26] = 1; it[28] = 32
            it.putInt(30, compression)
            masks?.forEachIndexed { n, mask -> it.putInt(54 + n * 4, mask) }
            it.putInt(start, 0xAA1E1E); it.putInt(start + 4, 0x145A3C)
        }
    }

    private fun ByteArray.putInt(at: Int, value: Int) = repeat(4) { this[at + it] = (value shr 8 * it).toByte() }
}
