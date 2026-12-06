// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** fork (6 Dec): an address field takes a typed or pasted scheme off its text without losing what comes next. */
class AddressSchemeTest {

    @Test
    fun typingTheSchemeTakesItOffAndKeepsTheCursorAtTheEnd() {
        val (https, rest) = takeOffScheme(TextFieldValue("http://", TextRange(7)))
        assertEquals(false, https)
        assertEquals(TextFieldValue("", TextRange(0)), rest)
    }

    @Test
    fun theNextKeyAfterTheSchemeIsKept() {
        // the field's own copy may still hold the scheme when the next key arrives
        val (https, rest) = takeOffScheme(TextFieldValue("http://1", TextRange(8)))
        assertEquals(false, https)
        assertEquals(TextFieldValue("1", TextRange(1)), rest)
    }

    @Test
    fun aPastedAddressKeepsItsSchemeAndAll() {
        val (https, rest) = takeOffScheme(TextFieldValue("HTTPS://komga.example:443/x", TextRange(27)))
        assertEquals(true, https)
        assertEquals("komga.example:443/x", rest.text)
        assertEquals(TextRange(19), rest.selection)
    }

    @Test
    fun onlyASchemeAtTheStartIsTakenOff() {
        val edit = TextFieldValue("host/?next=http://other", TextRange(5))
        val (https, rest) = takeOffScheme(edit)
        assertNull(https)
        assertEquals(edit, rest)
        assertEquals("host/?next=http://other", withoutScheme("https://host/?next=http://other"))
    }

    @Test
    fun aDoubledSchemeGoesWhole() {
        val (https, rest) = takeOffScheme(TextFieldValue("https://http://host", TextRange(3, 19)))
        assertEquals(false, https)
        assertEquals(TextFieldValue("host", TextRange(0, 4)), rest)
    }

    private fun AddressEdit.type(text: String, scheme: String = "http://") =
        edited(TextFieldValue(text, TextRange(text.length)), scheme)

    @Test
    fun typingInOneGoKeepsEveryKeyWhileTheValueComesBackLate() {
        val edit = AddressEdit("")
        val typed = "https://komga.example.org"
        val sent = (1..typed.length).map { edit.type(typed.take(it)) }
        assertEquals("https://komga.example.org", sent.last())
        // the screen's value lags behind: old values come back, some skipped, and change nothing
        listOf("", sent[3], sent[10], sent[11], sent.last()).forEach { edit.shownFor(it) }
        assertEquals(typed, edit.field.text)
        assertEquals(true, edit.hasOwnScheme)
        edit.settle()
        assertEquals(TextFieldValue("komga.example.org", TextRange(17)), edit.field)
        assertEquals(false, edit.hasOwnScheme)
    }

    @Test
    fun anAddressFromOutsideReplacesTheText() {
        val edit = AddressEdit("")
        edit.type("nas")
        edit.shownFor("http://nas")
        assertEquals(TextFieldValue("saved.host", TextRange(10)), edit.shownFor("https://saved.host"))
        // only the scheme changed from outside (the plain-http switch): the cursor stays
        edit.edited(TextFieldValue("saved.host", TextRange(2)), "https://")
        edit.shownFor("https://saved.host")
        assertEquals(TextRange(2), edit.shownFor("http://saved.host").selection)
    }

    @Test
    fun theValueAlwaysHasOneScheme() {
        val edit = AddressEdit("")
        assertEquals("https://host", edit.type("host", scheme = "https://"))
        assertEquals("http://host", edit.type("HTTP://host", scheme = "https://"))
        assertEquals("https://h", edit.type("http://https://h"))
    }
}
