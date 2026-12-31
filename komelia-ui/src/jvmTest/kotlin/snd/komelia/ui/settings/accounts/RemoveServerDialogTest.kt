// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.settings.accounts.AccountsLibrariesViewModel.Removing
import kotlin.test.Test
import kotlin.test.assertEquals

/** Remove on a server logged out of (the user, 6 Dec): keep its downloads as local libraries, or delete them. */
@OptIn(ExperimentalTestApi::class)
class RemoveServerDialogTest {
    private val heather = OfflineMediaServer(url = "http://heather:25600", name = "Heather")
    private val calls = mutableListOf<String>()

    @Composable
    private fun Dialog(removing: Removing) =
        RemoveServerDialog(removing, onRemove = { calls += "remove keep=$it" }, onDismiss = { calls += "dismiss" })

    @Test
    fun `keeping the downloads is chosen first`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true)) }

        onNodeWithText("Keep them as local libraries", useUnmergedTree = true).assertExists()
        onNodeWithText("Remove").performClick()

        assertEquals(listOf("remove keep=true"), calls)
    }

    @Test
    fun `deleting them is one choice away`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true)) }

        onNodeWithText("Delete them").performClick()
        onNodeWithText("Remove").performClick()

        assertEquals(listOf("remove keep=false"), calls)
    }

    @Test
    fun `the kept folder's new name is said`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true)) }

        onNodeWithText("Its download folder is renamed “Heather (kept)”.", substring = true).assertExists()
    }

    @Test
    fun `downloads in the app's own storage are said to go with the app`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true, goesWithTheApp = true)) }

        onNodeWithText("uninstalling the app deletes them", substring = true).assertExists()
        onNodeWithText("Remove").assertIsEnabled()
    }

    @Test
    fun `downloads in a folder of your own need no word about it`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true, goesWithTheApp = false)) }

        onNodeWithText("uninstalling the app", substring = true).assertDoesNotExist()
    }

    @Test
    fun `with nothing downloaded there is nothing to choose`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = false)) }

        onNodeWithText("Nothing from it is downloaded", substring = true).assertExists()
        onNodeWithText("Delete them").assertDoesNotExist()
        onNodeWithText("Remove").assertIsEnabled()
    }

    @Test
    fun `while it looks for downloads Remove waits`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = null)) }

        onNodeWithText("Remove").assertIsNotEnabled()
    }

    @Test
    fun `what went wrong stays beside the buttons`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true, error = "Nothing was changed.")) }

        onNodeWithText("Nothing was changed.").assertExists()
        onNodeWithText("Remove").assertIsEnabled()
    }

    @Test
    fun `once it is gone only Close is left`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true, error = "The books are in X.", gone = true)) }

        onNodeWithText("Remove").assertDoesNotExist()
        onNodeWithText("Close").performClick()
        assertEquals(listOf("dismiss"), calls)
    }

    @Test
    fun `while removing nothing can be pressed again`() = runComposeUiTest {
        setContent { Dialog(Removing(heather, hasDownloads = true, working = true)) }

        onNodeWithText("Remove").assertIsNotEnabled()
        onNodeWithText("Cancel").assertIsNotEnabled()
        onNodeWithText("Removing…").assertExists()
    }
}
