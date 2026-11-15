// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

private const val COVER_JPEG_QUALITY = 85

internal actual fun encodeCoverJpeg(pixels: ByteArray, width: Int, height: Int, bands: Int): ByteArray? {
    if (bands != 1 && bands != 4 || pixels.size < width * height * bands) return null
    // ARGB_8888 is stored as R, G, B, A bytes in memory: the same order as the decoder's RGBA
    val rgba = if (bands == 4) pixels else ByteArray(width * height * 4).also { out ->
        for (p in 0 until width * height) {
            val v = pixels[p]
            out[p * 4] = v
            out[p * 4 + 1] = v
            out[p * 4 + 2] = v
            out[p * 4 + 3] = 0xFF.toByte()
        }
    }
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba, 0, width * height * 4))
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, out)
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}
