// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.ui.LanguageChoice
import java.nio.file.Files
import java.util.Locale
import kotlin.io.path.createDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopLanguageChoiceTest {
    private val computers = Locale.getDefault()
    private val folder = Files.createTempDirectory("language-choice")
    private val file = folder.resolve("language.txt")

    @AfterTest
    fun back() = Locale.setDefault(computers)

    @Test
    fun aLanguageChosenIsUsedAtOnceAndAtTheNextStart() {
        val choice: LanguageChoice = DesktopLanguageChoice(file)
        assertTrue(choice.choose("pt-BR"))
        assertEquals("pt-BR", Locale.getDefault().toLanguageTag())
        assertEquals(1, choice.changes.value)

        Locale.setDefault(computers)
        val next = DesktopLanguageChoice(file)
        next.useTheOneKept()
        assertEquals("pt-BR", next.chosen())
        assertEquals("pt-BR", Locale.getDefault().toLanguageTag())
    }

    @Test
    fun withoutAChoiceItIsTheComputersOwnAgain() {
        val choice = DesktopLanguageChoice(file)
        choice.choose("de")
        assertTrue(choice.choose(null))
        assertNull(choice.chosen())
        assertEquals(computers, Locale.getDefault())
        assertFalse(file.exists())
    }

    @Test
    fun aFileThatHoldsNoLanguageIsPassedOver() {
        file.writeText("!! no language !!")
        val choice = DesktopLanguageChoice(file)
        choice.useTheOneKept()
        assertNull(choice.chosen())
        assertEquals(computers, Locale.getDefault())
    }

    @Test
    fun aChoiceThatCantBeKeptIsSaidAndStillUsed() {
        // a folder in the file's place: it can be neither read nor written
        file.createDirectory()
        val choice = DesktopLanguageChoice(file)
        choice.useTheOneKept()
        assertNull(choice.chosen())
        assertFalse(choice.choose("de"))
        assertEquals("de", choice.chosen())
        assertEquals("de", Locale.getDefault().toLanguageTag())
    }

    @Test
    fun theFileHoldsOnlyTheTag() {
        DesktopLanguageChoice(file).choose("zh-TW")
        assertEquals("zh-TW", file.readText())
    }
}
