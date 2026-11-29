// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.library.LibraryKinds
import snd.komelia.ui.library.LibraryMenuGroup
import snd.komelia.ui.library.LocalLibraryKinds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The desktop sidebar: servers that fold, what is said beside their names, and the button that hides it all. */
@OptIn(ExperimentalTestApi::class)
class SidebarTest {
    private val url = "http://heather:25600"
    private val calls = mutableListOf<String>()

    private fun group(name: String = "Heather", trouble: Trouble? = null) = LibraryMenuGroup(
        name, Color.Red, LibrarySource.Kind.SERVER, emptyList(), trouble, key = "server:$url", serverUrl = url,
    )

    private fun sidebar(troubles: Map<String, Trouble> = emptyMap()) = SidebarState(
        troubles = troubles,
        folded = emptySet(),
        onFold = { calls += "fold $it" },
        onTryAgain = { calls += "try again" },
        onSignIn = { calls += "sign in $it" },
    )

    @Composable
    private fun Heading(trouble: Trouble?, folded: Boolean = false) =
        CompositionLocalProvider(LocalOfflineMode provides MutableStateFlow(false)) {
            Column { SidebarHeading(group(trouble = trouble), folded, sidebar()) }
        }

    @Test
    fun `a click on a server folds it`() = runComposeUiTest {
        setContent { Heading(null) }
        onNodeWithText("Heather", useUnmergedTree = true).performClick()
        assertEquals(listOf("fold server:$url"), calls)
    }

    @Test
    fun `not answering - the label asks again without folding`() = runComposeUiTest {
        setContent { Heading(Trouble.NOT_ANSWERING) }
        onNodeWithText("Not answering", useUnmergedTree = true).performClick()
        assertEquals(listOf("try again"), calls)
        onNodeWithText("Asking…", useUnmergedTree = true).assertExists()
        mainClock.advanceTimeBy(4000)
        onNodeWithText("Not answering", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the sign-in ran out - the label signs in to that server, also when it's folded`() = runComposeUiTest {
        setContent { Heading(Trouble.SIGN_IN_AGAIN, folded = true) }
        onNodeWithText("Sign in again", useUnmergedTree = true).performClick()
        assertEquals(listOf("sign in $url"), calls)
    }

    @Test
    fun `a server without libraries here is listed while there is something to say about it`() = runComposeUiTest {
        val server = OfflineMediaServer(url = url, name = "Heather", signedIn = true)
        var troubles by mutableStateOf(mapOf(url to Trouble.NOT_ANSWERING))
        var groups = emptyList<LibraryMenuGroup>()
        setContent {
            CompositionLocalProvider(LocalLibraryKinds provides LibraryKinds(servers = listOf(server))) {
                groups = sidebarGroups(emptyList(), troubles)
            }
        }
        assertEquals(listOf("Heather" to Trouble.NOT_ANSWERING), groups.map { it.name to it.trouble })
        runOnIdle { troubles = emptyMap() }
        waitForIdle()
        assertEquals(emptyList(), groups)
    }

    @Test
    fun `headings only for several servers or folders, or with something to say`() {
        assertFalse(needsHeadings(listOf(group())))
        assertTrue(needsHeadings(listOf(group(trouble = Trouble.NOT_ANSWERING))))
        assertTrue(needsHeadings(listOf(group(), group("Iris"))))
    }

    @Test
    fun `the badge shows only while the sidebar is hidden and a server needs attention`() = runComposeUiTest {
        var hidden by mutableStateOf(true)
        var troubles by mutableStateOf(emptyMap<String, Trouble>())
        setContent { SidebarButton(hidden, troubles, onClick = {}) }
        fun badge() = onNodeWithContentDescription("A server needs attention", useUnmergedTree = true)
        badge().assertDoesNotExist()
        runOnIdle { troubles = mapOf(url to Trouble.GETTING_ITS_LIST) }
        badge().assertDoesNotExist()
        runOnIdle { troubles = mapOf(url to Trouble.NOT_ANSWERING) }
        badge().assertExists()
        runOnIdle { hidden = false }
        badge().assertDoesNotExist()
    }

    @Test
    fun `the button flashes for new trouble, not for the same trouble again`() {
        val new = NewTroubles()
        assertEquals(emptyList(), new.update(emptyMap()))
        assertEquals(listOf("a"), new.update(mapOf("a" to Trouble.NOT_ANSWERING)))
        assertEquals(emptyList(), new.update(mapOf("a" to Trouble.NOT_ANSWERING)))
        assertEquals(listOf("b"), new.update(mapOf("a" to Trouble.NOT_ANSWERING, "b" to Trouble.SIGN_IN_AGAIN)))
        assertEquals(emptyList(), new.update(mapOf("a" to Trouble.NOT_ANSWERING)))
        assertEquals(emptyList(), new.update(mapOf("a" to Trouble.GETTING_ITS_LIST)))
    }
}
