// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_open_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_title
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.OutdatedCopyPrompt")

enum class OutdatedCopyChoice { OPEN_DOWNLOADED, DOWNLOAD_UPDATE }

/**
 * Detects that a book is about to be read from a downloaded copy that is older than the server's file
 * (when the "check downloaded books for newer versions" setting is on) and starts the update download.
 */
class OutdatedCopyCheck(
    private val bookApi: KomgaBookApi,
    private val isOffline: Flow<Boolean>,
    private val enabled: Flow<Boolean>,
    private val taskEmitter: OfflineTaskEmitter,
) {
    /** The book if the user should be asked about an outdated downloaded copy, otherwise null. */
    suspend fun findOutdatedCopy(bookId: KomgaBookId): KomeliaBook? {
        return try {
            // the update can only be downloaded while online, and streaming already reads the server's file
            if (!enabled.first() || isOffline.first()) return null
            if (!bookApi.isContentLocal(bookId)) return null
            bookApi.getOne(bookId).takeIf { it.downloaded && it.isLocalFileOutdated }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "Failed to check downloaded copy of book $bookId" }
            null
        }
    }

    suspend fun downloadUpdate(book: KomeliaBook) {
        taskEmitter.downloadBook(book.id)
    }
}

/** Lets a reader suspend until the user decides what to do with an outdated downloaded copy. */
class OutdatedCopyPrompt {
    internal var request by mutableStateOf<CompletableDeferred<OutdatedCopyChoice>?>(null)
        private set

    suspend fun ask(): OutdatedCopyChoice {
        val choice = CompletableDeferred<OutdatedCopyChoice>()
        request = choice
        return try {
            choice.await()
        } finally {
            request = null
        }
    }
}

@Composable
fun rememberOutdatedCopyPrompt() = remember { OutdatedCopyPrompt() }

@Composable
fun OutdatedCopyDialog(prompt: OutdatedCopyPrompt) {
    val request = prompt.request ?: return
    AlertDialog(
        // dismissing keeps the non-destructive choice
        onDismissRequest = { request.complete(OutdatedCopyChoice.OPEN_DOWNLOADED) },
        title = { Text(stringResource(Res.string.reader_outdated_copy_title)) },
        text = { Text(stringResource(Res.string.reader_outdated_copy_message)) },
        confirmButton = {
            TextButton(onClick = { request.complete(OutdatedCopyChoice.DOWNLOAD_UPDATE) }) {
                Text(stringResource(Res.string.reader_outdated_copy_download))
            }
        },
        dismissButton = {
            TextButton(onClick = { request.complete(OutdatedCopyChoice.OPEN_DOWNLOADED) }) {
                Text(stringResource(Res.string.reader_outdated_copy_open_local))
            }
        },
    )
}
