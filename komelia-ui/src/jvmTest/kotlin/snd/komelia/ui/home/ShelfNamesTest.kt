// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import snd.komelia.ui.home.edit.getDefaultFilters
import kotlin.test.Test

/** Home's own shelves are stored under one name in every language, and shown in the language the app is in. */
@OptIn(ExperimentalTestApi::class)
class ShelfNamesTest {
    @Test
    fun `each of Home's own shelves is shown under its name, and one the user named under theirs`() = runComposeUiTest {
        val own = getDefaultFilters().map { it.label }
        setContent { (own + "My own shelf").forEach { Text(shelfName(it)) } }
        (own + "My own shelf").forEach { onNodeWithText(it).assertExists() }
    }
}
