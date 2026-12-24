// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.fonts

import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The name a font of the user's own goes by in the text reader, which keeps it as the choice. */
class UserFontNameTest {
    private fun nameOf(font: String) = UserFont(font, Path("fonts", font)).canonicalName

    @Test
    fun `a font is known by the same name each time`() {
        for (font in listOf("Literata 2", "Ёлка", "明朝体", "---")) assertEquals(nameOf(font), nameOf(font), font)
        assertEquals("Literata 2", nameOf("Literata 2"), "as it was kept")
        assertNotEquals(nameOf("明朝体"), nameOf("Ёлка"))
    }
}
