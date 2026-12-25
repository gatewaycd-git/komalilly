// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Back in a reader that is a web page: the page closes what is open in it first. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackInPageTest {
    private var closed = 0
    private var told = 0

    private fun TestScope.back() = BackInPage(backgroundScope) { closed++ }

    /** The page's side, as in back.ts; it asks [times] times. */
    private fun TestScope.pageListens(back: BackInPage, times: Int = Int.MAX_VALUE) {
        backgroundScope.launch {
            repeat(times) {
                back.next()
                told++
            }
        }
        runCurrent()
    }

    @Test
    fun thePageIsAskedFirst() = runTest {
        val back = back()
        pageListens(back)
        repeat(3) {
            back.onBack()
            advanceTimeBy(5_000)
        }
        assertEquals(3 to 0, told to closed)
    }

    @Test
    fun withoutAPageThatListensTheBookIsClosed() = runTest {
        back().onBack()
        assertEquals(1, closed)
    }

    @Test
    fun aPageThatHangsDoesNotKeepTheBookOpen() = runTest {
        val back = back()
        pageListens(back, times = 1)
        back.onBack()
        advanceTimeBy(900)
        assertEquals(1 to 0, told to closed)
        advanceTimeBy(200)
        assertEquals(1, closed)
    }

    /** Pressed again before the page has done anything. */
    @Test
    fun pressedTwiceAtOnceItClosesTheBook() = runTest {
        val back = back()
        pageListens(back)
        back.onBack()
        back.onBack()
        assertEquals(1, closed)
    }
}
