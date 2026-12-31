// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.ui.text.font.FontWeight
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The names of buttons in the page about local libraries, written between pairs of stars. */
class BoldNamesTest {

    @Test
    fun whatStandsBetweenStarsIsBold() {
        val text = withBold("Press **Rescan** or **Add**.")
        assertEquals("Press Rescan or Add.", text.text)
        assertTrue(text.spanStyles.all { it.item.fontWeight == FontWeight.Bold })
        assertEquals(listOf("Rescan", "Add"), text.spanStyles.map { text.text.substring(it.start, it.end) })
        assertEquals("Nothing bold", withBold("Nothing bold").text)
    }

    @Test
    fun everyNameInTheManualIsClosed() {
        val strings = File("src/commonMain/composeResources/values/strings.xml").readLines()
        val open = strings.filter { "local_help_" in it && it.split("**").size % 2 == 0 }
        assertEquals(emptyList(), open)
    }
}
