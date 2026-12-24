// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_out_of_memory
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_details
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import snd.komelia.ui.error.plainError
import snd.komelia.technicalText
import snd.komelia.errorKind
import snd.komelia.ErrorKind
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_damaged_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_local_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_network
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_not_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_not_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_unknown
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_unsupported
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_unsupported_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_retry
import io.ktor.client.plugins.ResponseException
import kotlinx.io.IOException
import snd.komelia.image.DamagedScanException
import snd.komelia.image.UnsupportedPictureException
import snd.komelia.image.UnsupportedScanException
import snd.komelia.offline.mediacontainer.BookNotDownloadedException
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.ChooseFolderAgainFlow
import snd.komelia.ui.common.components.currentBudStatus
import androidx.compose.runtime.collectAsState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_error_file_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_choose_again
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Loads the failed page again, provided by the reader around each page (null: no retry there). */
val LocalReaderPageRetry = compositionLocalOf<(() -> Unit)?> { null }

/** What most likely went wrong with a page, for a sentence a reader can act on. */
enum class PageErrorKind(val message: StringResource) {
    /** Komga answered 404: the book's file moved or is gone. */
    NOT_FOUND(Res.string.reader_page_error_not_found),

    /** 401 / 403: the login is no longer accepted. */
    REFUSED(Res.string.reader_page_error_refused),

    /** Komga's Java ran out of memory making the page. */
    OUT_OF_MEMORY(Res.string.error_out_of_memory),

    /** Any other answer from the server (5xx and the rest). */
    SERVER(Res.string.reader_page_error_server),

    /** No answer: the connection failed or timed out. */
    NETWORK(Res.string.reader_page_error_network),

    /** The server is out of reach and the book isn't downloaded, so the device has no pages for it. */
    NOT_DOWNLOADED(Res.string.reader_page_error_not_downloaded),

    /** Reading or decoding the downloaded copy failed. */
    LOCAL_FILE(Res.string.reader_page_error_local),

    /** fork: the same for a book of a library added from the device: there is nothing to download again. */
    LOCAL_LIBRARY_FILE(Res.string.reader_page_error_local_library),

    /** fork (19 Dec): the system no longer lets the app read the book's folder (after a restore onto a new phone). */
    FOLDER_NO_LEAVE(Res.string.reader_page_error_no_leave),

    /** fork (19 Dec): a computer's file permissions don't let the app read the book's file (not damaged, not moved). */
    FILE_NO_LEAVE(Res.string.reader_page_error_file_no_leave),

    /** fork: a kind of picture the app can't show, however often it is tried. */
    UNSUPPORTED(Res.string.reader_page_error_unsupported),

    /** fork (24 Dec): the same for a scan in a PDF (on a computer). */
    UNSUPPORTED_SCAN(Res.string.reader_page_error_unsupported_scan),

    /** fork (24 Dec): the page is a scan that is damaged in the book's file, or too large for the memory. */
    DAMAGED_SCAN(Res.string.reader_page_error_damaged_scan),
    UNKNOWN(Res.string.reader_page_error_unknown);

    val canBeTriedAgain get() = this != UNSUPPORTED && this != UNSUPPORTED_SCAN
}

/**
 * [isLocalLibrary]: the book is in a library added from the device; [noLeave]: the system no longer lets the app read
 * its folder (also told by Android's "Permission Denial", a SecurityException).
 */
fun pageErrorKind(
    error: Throwable,
    isLocalCopy: Boolean?,
    isLocalLibrary: Boolean = false,
    noLeave: Boolean = false,
): PageErrorKind {
    val noLeaveKind = if (isLocalLibrary) noLeaveKind(error, noLeave) else null
    if (noLeaveKind != null) return noLeaveKind
    val pictureKind = pictureKind(error, isDownloaded = isLocalCopy == true && !isLocalLibrary)
    if (pictureKind != null) return pictureKind
    if (errorKind(error) == ErrorKind.SERVER_OUT_OF_MEMORY) return PageErrorKind.OUT_OF_MEMORY
    if (error is ResponseException) {
        return when (error.response.status.value) {
            404 -> PageErrorKind.NOT_FOUND
            401, 403 -> PageErrorKind.REFUSED
            else -> PageErrorKind.SERVER
        }
    }
    if (error is BookNotDownloadedException) return PageErrorKind.NOT_DOWNLOADED
    if (isLocalLibrary) return PageErrorKind.LOCAL_LIBRARY_FILE
    if (isLocalCopy == true) return PageErrorKind.LOCAL_FILE
    if (error is IOException) return PageErrorKind.NETWORK
    return PageErrorKind.UNKNOWN
}

/** A picture that arrived and can't be shown; null when that isn't it. */
private fun pictureKind(error: Throwable, isDownloaded: Boolean): PageErrorKind? {
    val picture = generateSequence(error) { it.cause }.take(10).firstOrNull { it is UnsupportedPictureException }
    return when (picture) {
        null -> null
        is UnsupportedScanException -> PageErrorKind.UNSUPPORTED_SCAN
        // a downloaded copy can be downloaded again, and its message says so
        is DamagedScanException -> if (isDownloaded) PageErrorKind.LOCAL_FILE else PageErrorKind.DAMAGED_SCAN
        else -> PageErrorKind.UNSUPPORTED
    }
}

/** A local library's folder or file the system no longer lets the app read; null when that isn't it. */
private fun noLeaveKind(error: Throwable, noLeave: Boolean): PageErrorKind? {
    val causes = generateSequence(error) { it.cause }.take(10)
    if (noLeave || causes.any { it::class.simpleName == "SecurityException" }) return PageErrorKind.FOLDER_NO_LEAVE
    val shutOut = causes.any {
        it::class.simpleName == "AccessDeniedException" || it.message?.contains("Permission denied", true) == true
    }
    return if (shutOut) PageErrorKind.FILE_NO_LEAVE else null
}

/**
 * A failed page: a page-sized card with what went wrong in plain words, the technical message in small print and
 * Try again. It was the exception's class name and message in red on the black reader background.
 */
@Composable
fun PageErrorCard(error: Throwable) {
    val isLocal = LocalReaderIsLocalCopy.current
    // fork (19 Dec): its folder's mark beside the bud, when the system's leave to read it is gone
    val bud = currentBudStatus()
    val libraryId = LocalReaderLibraryId.current
    val noLeaveMark = bud?.marks?.collectAsState()?.value
        ?.firstOrNull { it.noLeave && libraryId != null && libraryId in it.libraryIds }
    val kind = pageErrorKind(error, isLocal, LocalReaderIsLocalLibrary.current, noLeave = noLeaveMark != null)
    val retry = LocalReaderPageRetry.current
    var choosingAgain by remember { mutableStateOf(false) }
    val chooseAgain = bud?.chooseAgain
    if (choosingAgain && noLeaveMark != null && chooseAgain != null) {
        ChooseFolderAgainFlow(noLeaveMark, chooseAgain) {
            choosingAgain = false
            retry?.invoke()
        }
    }
    Box(
        modifier = Modifier.fillMaxHeight().aspectRatio(0.7f).background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 320.dp).padding(20.dp),
        ) {
            val offline = kind == PageErrorKind.NETWORK || kind == PageErrorKind.NOT_DOWNLOADED
            Icon(
                if (offline) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(40.dp),
            )
            Text(
                stringResource(Res.string.reader_page_error_title),
                style = MaterialTheme.typography.titleMedium,
                color = Color.Black,
            )
            Text(
                // out of memory: names the server, as that's where something can be done about it
                if (kind == PageErrorKind.OUT_OF_MEMORY) plainError(error) else stringResource(kind.message),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Black,
                textAlign = TextAlign.Center,
            )
            if (kind == PageErrorKind.FOLDER_NO_LEAVE && noLeaveMark != null && chooseAgain != null) Button(
                onClick = { choosingAgain = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
            ) {
                Text(stringResource(Res.string.status_folder_choose_again))
            } else if (retry != null && kind.canBeTriedAgain) Button(
                onClick = retry,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(Res.string.reader_page_retry))
            }
            var showDetails by remember(error) { mutableStateOf(false) }
            Text(
                if (showDetails) technicalText(error) else stringResource(Res.string.error_page_details),
                style = MaterialTheme.typography.bodySmall,
                color = Color.DarkGray,
                textAlign = TextAlign.Center,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(role = Role.Button) { showDetails = !showDetails }.padding(8.dp),
            )
        }
    }
}
