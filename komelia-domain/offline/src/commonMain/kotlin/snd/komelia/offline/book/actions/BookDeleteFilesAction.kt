package snd.komelia.offline.book.actions

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import snd.komelia.offline.action.OfflineAction

expect class BookDeleteFilesAction(downloadsDirectory: Flow<PlatformFile>) : OfflineAction {
    /** Fails with a DownloadNotDeletedException when the file is still there (fork, 23 Dec: it said nothing). */
    suspend fun execute(file: PlatformFile)
}
