// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.UnreadableArchiveException
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Renders PDF pages with the platform [PdfRenderer].
 *
 * PdfRenderer allows only one open page at a time and is not thread safe, so all access is serialized.
 * The most recently used document is kept open to avoid reopening the file for every page, as long as it is still the
 * file there.
 */
class PdfRendererExtractor(
    private val context: Context,
    private val passwords: ArchivePasswords = ArchivePasswords(),
) : PdfExtractor {
    private val lock = Any()
    private val check = PdfCheck(context)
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

    override fun opensWith(file: PlatformFile, password: String): Boolean = try {
        // the renderer closes the descriptor with itself
        val fd = descriptorOf(file)
        val renderer = try {
            rendererWith(fd, password)
        } catch (e: Exception) {
            runCatching { fd.close() }
            throw e
        }
        renderer.close()
        true
    } catch (_: SecurityException) {
        false
    }

    private fun rendererFor(file: PlatformFile): PdfRenderer {
        val fd = descriptorOf(file)
        val key = keyOf(file, fd)
        openRenderer?.let {
            if (openKey == key) {
                fd.close()
                return it
            }
        }

        closeCurrent()
        val renderer = try {
            check.check(fd)
            PdfRenderer(fd)
        } catch (e: SecurityException) {
            runCatching { fd.close() }
            return unlocked(file, e).also { openKey = key }
        } catch (e: Exception) {
            runCatching { fd.close() }
            throw e
        }
        openKey = key
        openFd = fd
        openRenderer = renderer
        return renderer
    }

    /** Android says with a [SecurityException] that a PDF needs a password, or another one. */
    private fun unlocked(file: PlatformFile, cause: SecurityException): PdfRenderer {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            throw UnreadableArchiveException(LocalBookTrouble.PDF_PASSWORD, cause)
        }
        for (password in passwords.known) {
            val fd = descriptorOf(file)
            try {
                return rendererWith(fd, password).also {
                    openFd = fd
                    openRenderer = it
                }
            } catch (_: SecurityException) {
                runCatching { fd.close() }
            } catch (e: Exception) {
                runCatching { fd.close() }
                throw e
            }
        }
        throw UnreadableArchiveException(LocalBookTrouble.NEEDS_PASSWORD, cause)
    }

    private fun rendererWith(fd: ParcelFileDescriptor, password: String): PdfRenderer =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            check.check(fd)
            PdfRenderer(fd)
        } else PdfRenderer(fd, LoadParams.Builder().setPassword(password).build())

    private fun descriptorOf(file: PlatformFile): ParcelFileDescriptor = when (val it = file.androidFile) {
        is AndroidFile.FileWrapper -> ParcelFileDescriptor.open(it.file, ParcelFileDescriptor.MODE_READ_ONLY)
        is AndroidFile.UriWrapper -> context.contentResolver.openFileDescriptor(it.uri, "r")
            ?: throw IOException("Failed to open file descriptor for ${it.uri}")
    }

    /** Another one when the file at this place was replaced, or written to, since it was opened. */
    private fun keyOf(file: PlatformFile, fd: ParcelFileDescriptor): String {
        val place = when (val it = file.androidFile) {
            is AndroidFile.FileWrapper -> it.file.absolutePath
            is AndroidFile.UriWrapper -> it.uri.toString()
        }
        val state = try {
            Os.fstat(fd.fileDescriptor).let { "${it.st_ino} ${it.st_size} ${it.st_mtime}" }
        } catch (_: ErrnoException) {
            "${fd.statSize}" // some storage apps hand out what isn't a file
        }
        return "$place $state"
    }

    private fun closeCurrent() {
        runCatching { openRenderer?.close() }
        runCatching { openFd?.close() }
        openRenderer = null
        openFd = null
        openKey = null
    }
}
