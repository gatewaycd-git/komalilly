// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

internal actual fun encodeCoverJpeg(pixels: ByteArray, width: Int, height: Int, bands: Int): ByteArray? {
    if (bands != 1 && bands != 4 || pixels.size < width * height * bands) return null
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val i = (y * width + x) * bands
            val r = pixels[i].toInt() and 0xFF
            val g = if (bands == 4) pixels[i + 1].toInt() and 0xFF else r
            val b = if (bands == 4) pixels[i + 2].toInt() and 0xFF else r
            image.setRGB(x, y, (r shl 16) or (g shl 8) or b)
        }
    }
    return ByteArrayOutputStream().use { out ->
        if (ImageIO.write(image, "jpeg", out)) out.toByteArray() else null
    }
}
