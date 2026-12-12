// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class TimeToReadTest {
    @Test
    fun twoSentencesStayLongerThanTwoWords() {
        val short = timeToRead("Book added")
        val long = timeToRead("This book's file was replaced. Here is the new one, from the same page.")
        assertTrue(short < 3.seconds, "$short")
        assertTrue(long > 5.seconds, "$long")
    }

    @Test
    fun noNoticeStaysForGood() = assertEquals(10.seconds, timeToRead("word ".repeat(200)))
}
