// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

private const val JPEG_QUALITY = 90

/**
 * Draws with Android's own PDF support, which reads from a file: each page is put in [directory] for as long as it
 * is being drawn. [checkFirst] throws what opening it would (on Android 8 that spoils all others).
 * [screenShortSide] is the screen's, in pixels (see [pdfPageSize]).
 */
class AndroidPdfPageDrawer(
    private val directory: File,
    private val checkFirst: (ParcelFileDescriptor) -> Unit,
    private val screenShortSide: () -> Int,
) : PdfPageDrawer {
    // Android draws one PDF page at a time anyway, and each takes a bitmap of up to 48 MB
    private val oneAtATime = Mutex()

    override suspend fun draw(pdf: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        oneAtATime.withLock {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("can't make $directory")
            val file = File.createTempFile("page", ".pdf", directory)
            try {
                file.writeBytes(pdf)
                drawFirstPage(file)
            } catch (e: OutOfMemoryError) {
                throw IOException("not enough memory to draw the page", e)
            } finally {
                file.delete()
            }
        }
    }

    private fun drawFirstPage(file: File): ByteArray =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            checkFirst(descriptor)
            PdfRenderer(descriptor).use { document ->
                document.openPage(0).use { page -> page.toJpeg() }
            }
        }

    private fun PdfRenderer.Page.toJpeg(): ByteArray {
        val size = pdfPageSize(width, height, screenShortSide())
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            // PDF pages are transparent; without a background they come out black
            bitmap.eraseColor(Color.WHITE)
            render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return ByteArrayOutputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out))
                    throw IOException("can't save the drawn page")
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
