// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import snd.komelia.ui.library.BrowseHeaderSearch
import snd.komelia.ui.library.SearchBoxOrIcon
import kotlin.test.Test
import kotlin.test.assertEquals

/** Browse's header in one row: what the library's name leaves for the search box. */
class SearchBoxOrIconTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the box where its text can be read, the magnifier where not`() = runDesktopComposeUiTest(900, 100) {
        var left by mutableStateOf(60.dp) // the Moto on its side with "Many Books"
        var squeezed: Boolean? = null
        val search = BrowseHeaderSearch("", {}, "Search books", 0, {})
        setContent {
            Box(Modifier.width(left)) { SearchBoxOrIcon(search, { squeezed = it }, icon = { Text("magnifier") }) }
        }
        onNodeWithText("magnifier").assertIsDisplayed()
        onNodeWithText("Search books").assertDoesNotExist()
        assertEquals(true, squeezed)
        left = 200.dp
        waitForIdle()
        onNodeWithText("Search books").assertIsDisplayed()
        onNodeWithText("magnifier").assertDoesNotExist()
        assertEquals(false, squeezed)
    }
}
