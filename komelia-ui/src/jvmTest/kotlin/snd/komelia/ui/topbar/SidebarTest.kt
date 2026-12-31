// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.LibraryTab
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** The desktop sidebar: Home, Browse with its Series and Books, Settings, and the button that hides it all. */
@OptIn(ExperimentalTestApi::class)
class SidebarTest {
    private val calls = mutableListOf<String>()

    private fun ComposeUiTest.sidebar(screen: Screen, tab: LibraryTab = LibraryTab.SERIES) = setContent {
        Box(Modifier.height(400.dp)) {
            NavBarContent(
                currentScreen = screen,
                browseTab = tab,
                onHomeClick = { calls += "home" },
                onBrowseClick = { calls += "browse" },
                onBrowseTabClick = { calls += "browse $it" },
                onSettingsClick = { calls += "settings" },
                taskQueueStatus = null,
            )
        }
    }

    private fun ComposeUiTest.picture(name: String) = ImageIO.write(
        onRoot().captureToImage().toAwtImage(), "png",
        File("build/test-pictures").apply { mkdirs() }.resolve("sidebar-$name.png"),
    )

    @Test
    fun `each row leads to its page`() = runComposeUiTest {
        sidebar(HomeScreen())
        picture("home")
        for (row in listOf("Home", "Browse", "Series", "Books", "Settings")) {
            onNodeWithText(row, useUnmergedTree = true).performClick()
        }
        assertEquals(listOf("home", "browse", "browse SERIES", "browse BOOKS", "settings"), calls)
    }

    @Test
    fun `Browse shows which of its tabs is open`() = runComposeUiTest {
        sidebar(LibraryScreen(), LibraryTab.BOOKS)
        picture("books")
        onNodeWithText("Books", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the button says what it does`() = runComposeUiTest {
        var hidden by mutableStateOf(true)
        setContent { SidebarButton(hidden, onClick = { hidden = !hidden }) }
        onNodeWithContentDescription("Show the sidebar (Ctrl+B)", useUnmergedTree = true).performClick()
        onNodeWithContentDescription("Hide the sidebar (Ctrl+B)", useUnmergedTree = true).assertExists()
    }
}
