// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.filebrowser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import snd.komelia.komga.api.KomgaFileSystemApi
import snd.komelia.ui.error.plainErrorText
import snd.komga.client.common.toErrorResponse
import snd.komga.client.filesystem.DirectoryListing
import snd.komga.client.filesystem.DirectoryRequest
import kotlin.coroutines.cancellation.CancellationException

private val logger = KotlinLogging.logger("snd.komelia.ui.dialogs.filebrowser.FileBrowserDialogViewModel")

class FileBrowserDialogViewModel(private val filesystemApi: KomgaFileSystemApi) {
    var selectedPath by mutableStateOf("/")
        private set
    var directoryListing by mutableStateOf<DirectoryListing?>(null)
        private set

    /** What kept the last folder asked for from being shown, in plain words. */
    var problem by mutableStateOf<String?>(null)
        private set
    private var asked = ""

    suspend fun selectDirectory(path: String) {
        asked = path
        try {
            directoryListing = filesystemApi.getDirectoryListing(DirectoryRequest(path))
            selectedPath = path
            problem = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientRequestException) {
            logger.catching(e)
            problem = e.toErrorResponse()?.message ?: plainErrorText(e)
        } catch (e: Exception) {
            // fork (24 Dec): a server that is down, or in trouble: nothing was said, and the dialog stayed empty
            logger.catching(e)
            problem = plainErrorText(e)
        }
    }

    suspend fun tryAgain() = selectDirectory(asked)
}
