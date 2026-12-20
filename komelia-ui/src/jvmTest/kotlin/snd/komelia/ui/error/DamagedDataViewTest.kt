// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** fork (19 Dec): the page shown in place of the app when one of its databases is damaged. */
@OptIn(ExperimentalTestApi::class)
class DamagedDataViewTest {

    private fun ComposeUiTest.picture(name: String) {
        val folder = File("build/test-pictures").apply { mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, name))
    }

    @Test
    fun itSaysWhichDataAndRepairsAndSaysWhatCameThrough() = runComposeUiTest {
        val outcome = CompletableDeferred<RepairOutcome>()
        var continued = false
        setContent {
            DamagedDataView(
                file = DamagedFile.OFFLINE,
                noticedWhileRunning = false,
                technicalDetails = "SQLITE_NOTADB",
                repair = { outcome.await() },
                onContinue = { continued = true },
                onNotNow = null,
                onExit = {},
            )
        }
        onNodeWithText("servers, downloads, local libraries and reading progress", substring = true).assertIsDisplayed()
        assertEquals(0, onAllText("Not now"), "no starting without it: the file doesn't open")
        picture("damaged-asking.png")

        onNodeWithText("Repair").performClick()
        onNodeWithText("Repairing…").assertIsDisplayed()
        outcome.complete(
            RepairOutcome(
                keptAt = "/data/damaged",
                whole = listOf(DataKind.SETTINGS),
                part = listOf(DataKind.PROGRESS),
                none = listOf(DataKind.SERVERS),
            )
        )
        waitForIdle()
        onNodeWithText("Couldn’t be saved: servers and sign-ins.").assertIsDisplayed()
        onNodeWithText("Partly saved, some of it couldn’t be read: reading progress.").assertIsDisplayed()
        onNodeWithText("Sign in to your servers again.").assertIsDisplayed()
        onNodeWithText("/data/damaged", substring = true).assertIsDisplayed()
        picture("damaged-repaired.png")
        onNodeWithText("Continue").performClick()
        assertTrue(continued)
    }

    @Test
    fun foundWhileInUseItCanStartWithoutTheRepair() = runComposeUiTest {
        var notNow = false
        setContent {
            DamagedDataView(
                file = DamagedFile.APP,
                noticedWhileRunning = true,
                technicalDetails = "",
                repair = { error("not asked") },
                onContinue = {},
                onNotNow = { notNow = true },
                onExit = {},
            )
        }
        onNodeWithText("found damaged while Komalilly was in use", substring = true).assertIsDisplayed()
        onNodeWithText("Not now").performClick()
        assertTrue(notNow)
    }

    @Test
    fun aRepairThatFailsSaysWhyInPlainWordsAndCanBeTriedAgain() = runComposeUiTest {
        var tries = 0
        setContent {
            DamagedDataView(
                file = DamagedFile.APP,
                noticedWhileRunning = false,
                technicalDetails = "",
                repair = {
                    tries++
                    throw IOException("No space left on device")
                },
                onContinue = {},
                onNotNow = null,
                onExit = {},
            )
        }
        onNodeWithText("Repair").performClick()
        waitForIdle()
        onNodeWithText("This device is full", substring = true).assertIsDisplayed()
        onNodeWithText("Try again").performClick()
        waitForIdle()
        assertEquals(2, tries)
    }

    private fun ComposeUiTest.onAllText(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
