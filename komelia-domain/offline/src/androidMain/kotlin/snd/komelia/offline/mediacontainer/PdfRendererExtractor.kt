// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.PlatformFile
import java.io.ByteArrayOutputStream

/**
 * Renders PDF pages with the platform [PdfRenderer].
 *
 * PdfRenderer allows only one open page at a time and is not thread safe, so all access is serialized.
 * The most recently used document is kept open to avoid reopening the file for every page.
 */
class PdfRendererExtractor(private val context: Context) : PdfExtractor {
    private val lock = Any()
    private var openKey: String? = null
    private var openFd: ParcelFileDescriptor? = null
    private var openRenderer: PdfRenderer? = null

    override fun renderPage(file: PlatformFile, pageIndex: Int): ByteArray = synchronized(lock) {
        val renderer = rendererFor(file)
        require(pageIndex in 0 until renderer.pageCount) {
            "Page index $pageIndex is out of bounds. Document has ${renderer.pageCount} pages"
        }

        renderer.openPage(pageIndex).use { page ->
            val (width, height) = pdfRenderSize(page.width.toFloat(), page.height.toFloat())
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                // pdf pages are transparent; without a background they decode as black
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, PDF_PAGE_JPEG_QUALITY, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    override fun pageCount(file: PlatformFile): Int = synchronized(lock) { rendererFor(file).pageCount }

    private fun rendererFor(file: PlatformFile): PdfRenderer {
        val androidFile = file.androidFile
        val key = when (androidFile) {
            is AndroidFile.FileWrapper -> androidFile.file.absolutePath
            is AndroidFile.UriWrapper -> androidFile.uri.toString()
        }
        openRenderer?.let { if (openKey == key) return it }

        closeCurrent()
        val fd = when (androidFile) {
            is AndroidFile.FileWrapper ->
                ParcelFileDescriptor.open(androidFile.file, ParcelFileDescriptor.MODE_READ_ONLY)

            is AndroidFile.UriWrapper ->
                checkNotNull(context.contentResolver.openFileDescriptor(androidFile.uri, "r")) {
                "Failed to open file descriptor for ${androidFile.uri}"
            }
        }
        val renderer = try {
            PdfRenderer(fd)
        } catch (e: Exception) {
            fd.close()
            throw e
        }
        openKey = key
        openFd = fd
        openRenderer = renderer
        return renderer
    }

    private fun closeCurrent() {
        runCatching { openRenderer?.close() }
        runCatching { openFd?.close() }
        openRenderer = null
        openFd = null
        openKey = null
    }
}
