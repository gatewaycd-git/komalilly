// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.ui.heartbeat.ServerMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where the bud sits in a title row (the user, 10 Dec): in the middle, whatever the title; a title too long for its
 * half moves it right only where the row allows (Settings pages), and otherwise stops short of it.
 */
@OptIn(ExperimentalTestApi::class)
class BudCentredRowTest {
    private val status = BudStatus(
        marks = MutableStateFlow(emptyList<ServerMark>()),
        showingDownloads = MutableStateFlow(false),
        canGoOffline = MutableStateFlow(false),
        tryNow = {},
        signIn = {},
        goOffline = {},
    )

    private fun ComposeUiTest.row(title: String, mayPush: Boolean) = setContent {
        CompositionLocalProvider(LocalBudStatus provides status) {
            BudCentredRow(Modifier.width(400.dp), titleMayPushBud = mayPush) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("title"))
            }
        }
    }

    private fun ComposeUiTest.bud() =
        onNodeWithContentDescription("What's happening with the servers").getBoundsInRoot()
    private fun ComposeUiTest.title() = onNodeWithTag("title").getBoundsInRoot()

    @Test
    fun `a short title leaves the bud in the middle`() = runComposeUiTest {
        row("Home", mayPush = true)
        val bud = bud()
        assertEquals(200f, (bud.left + bud.right).value / 2, 0.5f)
    }

    @Test
    fun `a long title moves the bud right where it may, never under it`() = runComposeUiTest {
        row("Accounts and libraries on this device", mayPush = true)
        assertTrue(bud().left > title().right, "the bud is right of the title")
        assertTrue((bud().left + bud().right).value / 2 > 200f, "moved right of the middle")
    }

    @Test
    fun `where it may not, a long title stops short of the bud in the middle`() = runComposeUiTest {
        row("Accounts and libraries on this device", mayPush = false)
        val bud = bud()
        assertEquals(200f, (bud.left + bud.right).value / 2, 0.5f)
        assertTrue(title().right <= bud.left, "the title stops before the bud")
    }
}
