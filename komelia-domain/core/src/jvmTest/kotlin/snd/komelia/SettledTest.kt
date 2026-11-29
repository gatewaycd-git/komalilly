// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** When a page reloads for changes on the server: soon for one, now and then for a scan. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettledTest {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 100)

    /** The seconds at which it was passed on. */
    private fun passedOn(takes: Long = 0, send: suspend TestScope.() -> Unit): List<Double> {
        val at = mutableListOf<Double>()
        runTest {
            backgroundScope.launch {
                changes.settled(clock = testTimeSource).collect {
                    at += testScheduler.currentTime / 1000.0
                    delay(takes)
                }
            }
            testScheduler.runCurrent()
            send()
            delay(120_000)
        }
        return at
    }

    @Test
    fun `one change is passed on at once`() = assertEquals(listOf(0.3), passedOn { changes.emit(Unit) })

    @Test
    fun `nothing without changes`() = assertEquals(emptyList(), passedOn { })

    @Test
    fun `several at once are passed on once`() =
        assertEquals(listOf(0.3), passedOn { repeat(20) { changes.emit(Unit) } })

    @Test
    fun `a ten minute scan is passed on about every half minute`() {
        val at = passedOn {
            repeat(6000) {
                changes.emit(Unit)
                delay(100)
            }
        }
        assertTrue(at.size in 20..23, "${at.size}")
        assertTrue(at.first() <= 2.0, "the first of it is seen soon: ${at.first()}")
    }

    @Test
    fun `after a calm while a change is passed on at once again`() {
        val at = passedOn {
            changes.emit(Unit)
            delay(20_000)
            changes.emit(Unit)
        }
        assertEquals(listOf(0.3, 20.3), at)
    }

    @Test
    fun `a change while the receiver is busy isn't lost`() {
        val at = passedOn(takes = 5_000) {
            changes.emit(Unit)
            delay(2_000)
            changes.emit(Unit)
        }
        assertEquals(2, at.size)
    }
}
