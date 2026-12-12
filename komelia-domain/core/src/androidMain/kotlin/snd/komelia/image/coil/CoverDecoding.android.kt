// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.RequiresApi
import coil3.Image
import coil3.asImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer

internal actual fun processorCount(): Int = Runtime.getRuntime().availableProcessors()

internal actual suspend fun decodeCoverByPlatform(
    encoded: ByteArray,
    width: Int,
    height: Int,
    crop: Boolean,
): Image? = withContext(Dispatchers.Default) {
    try {
        val cover = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(encoded, width, height, crop)
        else decodeOnAndroid8(encoded, width, height, crop)
        cover?.asImage()
    } catch (_: IOException) {
        null // not a kind of picture Android reads (or a damaged one): vips has a go at it
    } catch (_: IllegalArgumentException) {
        null // sizes it doesn't accept
    } catch (_: IllegalStateException) {
        null // it couldn't make the bitmap
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decode(encoded: ByteArray, width: Int, height: Int, crop: Boolean): Bitmap? {
    var sensible = true
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(encoded))) { decoder, info, _ ->
        val cut = coverCut(info.size.width, info.size.height, width, height, crop)
        if (cut == null) {
            sensible = false
            decoder.setTargetSize(1, 1)
        } else {
            decoder.setTargetSize(cut.scaledWidth, cut.scaledHeight)
            decoder.crop = Rect(cut.left, cut.top, cut.left + cut.width, cut.top + cut.height)
        }
    }
    return if (sensible) bitmap else null
}

/**
 * Android 8.0 and 8.1 don't have ImageDecoder yet. BitmapFactory, as fast, halves the picture while it reads it, as
 * often as leaves it at least as large as the cover; drawing it takes care of the rest. It doesn't turn pictures that
 * say they're sideways: those are left to vips, which does.
 */
internal fun decodeOnAndroid8(encoded: ByteArray, width: Int, height: Int, crop: Boolean): Bitmap? {
    val options = BitmapFactory.Options()
    options.inJustDecodeBounds = true
    BitmapFactory.decodeByteArray(encoded, 0, encoded.size, options)
    val cut = coverCut(options.outWidth, options.outHeight, width, height, crop)
    if (cut == null || isTurned(encoded)) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = halvings(options.outWidth, options.outHeight, cut)
    val read = BitmapFactory.decodeByteArray(encoded, 0, encoded.size, options) ?: return null

    val across = read.width.toFloat() / cut.scaledWidth
    val down = read.height.toFloat() / cut.scaledHeight
    val from = Rect(
        (cut.left * across).toInt(),
        (cut.top * down).toInt(),
        ((cut.left + cut.width) * across).toInt().coerceAtMost(read.width),
        ((cut.top + cut.height) * down).toInt().coerceAtMost(read.height),
    )
    val cover = Bitmap.createBitmap(cut.width, cut.height, Bitmap.Config.ARGB_8888)
    Canvas(cover).drawBitmap(read, from, Rect(0, 0, cut.width, cut.height), Paint(Paint.FILTER_BITMAP_FLAG))
    read.recycle()
    return cover
}

private fun isTurned(encoded: ByteArray): Boolean {
    val orientation = ExifInterface(ByteArrayInputStream(encoded))
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    return orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED
}
