// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LettersTest {
    /** As Komga counts them (seen on 1.23.5 and 1.30.1): its own letters only are A to Z, whatever the case. */
    @Test
    fun whatIsntAToZCountsUnderTheSign() {
        val letters = mapOf("o" to 3, "O" to 1, "z" to 1)
        val komga = letters + mapOf("\"" to 1, "1" to 2, "É" to 1, "ñ" to 1, "Ω" to 1, "ß" to 1, "" to 1)
        assertEquals(mapOf('#' to 8, 'O' to 4, 'Z' to 1), byLetter(komga))
        assertEquals(emptyMap(), byLetter(emptyMap()))
    }
}
