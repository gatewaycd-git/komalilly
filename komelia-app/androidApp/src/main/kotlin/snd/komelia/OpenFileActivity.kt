// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.app.Application
import android.net.Uri
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.offline.opened.IncomingFile
import snd.komelia.offline.opened.IncomingFileException
import snd.komelia.offline.opened.IncomingFiles
import snd.komelia.offline.opened.IncomingTrouble

/**
 * Komalilly as chosen in another app's "Open with": shows that one file and nothing else of the app, and Back returns
 * to the other app. The file is only read.
 */
class OpenFileActivity : KomalillyActivity() {
    private val held: HeldFile by viewModels()

    override val fileToOpen = object : FileToOpen {
        override suspend fun read(): IncomingFile {
            val uri = intent?.data ?: throw IncomingFileException(IncomingTrouble.GONE)
            return held.hold { files -> files.read(uri, intent.type ?: typeOf(uri)) }
        }

        override fun close() = finish()
    }

    /** The sender needn't say it; then the app that has the file may. */
    private fun typeOf(uri: Uri): String? = try {
        contentResolver.getType(uri)
    } catch (_: RuntimeException) {
        null
    }
}

/** The file being read. It outlives the activity when the device is turned, and lets go of the file after the last. */
class HeldFile(app: Application) : AndroidViewModel(app) {
    private val files = IncomingFiles(app)
    private var file: IncomingFile? = null

    suspend fun hold(read: suspend (IncomingFiles) -> IncomingFile): IncomingFile {
        file?.let { files.release(it) }
        return read(files).also { file = it }
    }

    override fun onCleared() {
        val file = file ?: return
        // its own scope is over
        CoroutineScope(Dispatchers.IO).launch { files.release(file) }
    }
}
