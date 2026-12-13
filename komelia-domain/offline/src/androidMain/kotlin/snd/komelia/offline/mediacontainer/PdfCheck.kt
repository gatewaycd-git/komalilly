// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import android.content.ContentProvider
import android.content.ContentProviderClient
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import java.io.File
import java.io.IOException

private const val FILE = "file"
private const val ERROR = "error"
private const val NEEDS_PASSWORD = "needsPassword"
private const val PROCESS = ":pdf_check"
private const val TRIES = 4
private const val PAUSE_MS = 60L

/**
 * Android 8 keeps the error of a PDF that can't be opened (damaged, or with a password) and gives it for every other
 * PDF after it, until the app is closed (its PdfUtils.cpp; Android 9 is the first without this). So there each file is
 * first opened in a process of its own, [PdfCheckProvider], and only one that opens is opened in the app.
 */
class PdfCheck(private val context: Context) {

    /** Throws as [PdfRenderer] does: a [SecurityException] when it needs a password. [fd] stays open. */
    fun check(fd: ParcelFileDescriptor) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return
        repeat(TRIES) { attempt ->
            // the process ends itself before it looks at a file after a bad one; Android starts it again when asked
            if (attempt > 0) Thread.sleep(PAUSE_MS * attempt)
            val answer = ask(fd) ?: return@repeat
            val error = answer.getString(ERROR) ?: return
            throw if (answer.getBoolean(NEEDS_PASSWORD)) SecurityException(error) else IOException(error)
        }
        throw IOException("The process that looks at PDFs gave no answer: this one may be what ends it")
    }

    private fun ask(fd: ParcelFileDescriptor): Bundle? {
        // an unstable one: with the usual kind, Android ends the app when the other process ends
        val client: ContentProviderClient = context.contentResolver
            .acquireUnstableContentProviderClient("${context.packageName}.pdf_check") ?: return null
        return try {
            client.call("check", null, Bundle().apply { putParcelable(FILE, fd) })
        } catch (_: RemoteException) {
            null
        } finally {
            client.close()
        }
    }

    companion object {
        /** This is the process that only looks at PDFs: nothing else of the app is to be started in it. */
        fun isItsProcess(): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return false
            val name = runCatching { File("/proc/self/cmdline").readText() }.getOrDefault("")
            return name.trim('\u0000').endsWith(PROCESS)
        }
    }
}

/** See [PdfCheck]. In the manifest with a process of its own; only this app can ask it. */
class PdfCheckProvider : ContentProvider() {
    private var isSpoiled = false

    @Synchronized
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        // from here on every answer would be the error of the last bad one
        if (isSpoiled) Process.killProcess(Process.myPid())
        @Suppress("DEPRECATION")
        val fd = extras?.getParcelable<ParcelFileDescriptor>(FILE) ?: return failure("No file was given", false)
        return try {
            PdfRenderer(fd).close()
            Bundle()
        } catch (e: SecurityException) {
            failure(e.message, needsPassword = true)
        } catch (e: Exception) {
            failure(e.message, needsPassword = false)
        }
    }

    private fun failure(message: String?, needsPassword: Boolean): Bundle {
        isSpoiled = true
        return Bundle().apply {
            putString(ERROR, message ?: "The PDF can't be opened")
            putBoolean(NEEDS_PASSWORD, needsPassword)
        }
    }

    override fun onCreate(): Boolean = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null
}
