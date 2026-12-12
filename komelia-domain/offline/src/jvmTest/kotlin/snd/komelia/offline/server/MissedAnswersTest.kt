// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class MissedAnswersTest {
    private val time = TestTimeSource()
    private val answers = MissedAnswers(confirmedAfter = 15.seconds, time = time)

    @Test
    fun askedSeveralTimesInAMomentConfirmsNothing() {
        repeat(3) {
            answers.missed()
            time += 1.seconds
        }
        assertTrue(answers.unsure.value)
    }

    @Test
    fun stillNoAnswerAfterAWhileIsConfirmed() {
        answers.missed()
        time += 15.seconds
        answers.missed()
        assertFalse(answers.unsure.value)
    }

    @Test
    fun anAnswerInBetweenStartsOver() {
        answers.missed()
        time += 14.seconds
        answers.forget()
        assertFalse(answers.unsure.value)
        time += 14.seconds
        answers.missed()
        assertTrue(answers.unsure.value)
    }
}
