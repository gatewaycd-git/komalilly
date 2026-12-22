// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Home and Browse without a library say so, with a button to where one is set up (the user, 22 Dec). */
@OptIn(ExperimentalTestApi::class)
class NoLibrariesTest {
    @Test
    fun `with a library to show there is nothing to say`() {
        assertNull(noLibraries(shown = 1, known = 3, waiting = false))
    }

    @Test
    fun `none at all, and all of them switched off, are told apart`() {
        assertEquals(NoLibraries.NONE, noLibraries(shown = 0, known = 0, waiting = false))
        assertEquals(NoLibraries.ALL_HIDDEN, noLibraries(shown = 0, known = 2, waiting = false))
    }

    @Test
    fun `while the server isn't answering it isn't said that there are none`() {
        assertNull(noLibraries(shown = 0, known = 0, waiting = true))
    }

    @Test
    fun `the button opens the set-up, also where the page has to scroll`() = runComposeUiTest {
        var opened = 0
        setContent {
            CompositionLocalProvider(LocalOpenLibrarySetup provides { opened++ }) {
                NoLibrariesContent(NoLibraries.NONE, Modifier.size(300.dp, 120.dp))
            }
        }

        onNodeWithText("No libraries").assertExists()
        onNodeWithText("Set up a library").performScrollTo().performClick()

        assertEquals(1, opened)
    }
}
