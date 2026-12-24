// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import snd.komelia.komga.api.KomgaFileSystemApi
import snd.komelia.ui.dialogs.filebrowser.DirectoryListing
import snd.komelia.ui.dialogs.filebrowser.FileBrowserDialogViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.filesystem.DirectoryListing as Listing
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Choosing a library's folder on the server. */
class ServerFolderDialogTest {
    @Test
    fun `a server that can't be reached is said, and the folders come once it can`() = runTest {
        var down = true
        val api = fake<KomgaFileSystemApi> { _, args ->
            suspending(args) { if (down) throw IOException("refused") else Listing(null, emptyList()) }
        }
        val dialog = FileBrowserDialogViewModel(api)

        val first = runCatching { dialog.selectDirectory("/comics") }
        assertEquals(null, first.exceptionOrNull())
        assertEquals(null, dialog.directoryListing)
        assertFalse(dialog.problem.isNullOrBlank())

        down = false
        dialog.tryAgain()
        assertEquals("/comics", dialog.selectedPath)
        assertEquals(emptyList(), dialog.directoryListing?.directories)
        assertEquals(null, dialog.problem)
    }

    /** As Komga 1.27 answers. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the folders are listed, and can be opened`() = runComposeUiTest {
        val answer = """{"parent":"/","directories":[{"type":"directory","name":"Shorts","path":"/data/Shorts"}]}"""
        var opened: String? = null
        setContent {
            DirectoryListing(Json.decodeFromString(answer), { opened = it }, rememberScrollState())
        }
        onNodeWithText("Shorts").performClick()
        assertEquals("/data/Shorts", opened)
    }
}
