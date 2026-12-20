// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.offline.local.LocalFolderWatch.Trouble
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** When the folders are looked at, and when one that can't be read is only noticed or confirmed missing. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalFolderWatchTest {
    private val comics = Trouble.Folder("comics", "Comics", colour = null)
    private var missing = emptyList<Trouble.Folder>()
    private var checks = 0
    private var checkFails = false
    private val visible = MutableStateFlow(true)

    private fun TestScope.watch() = LocalFolderWatch(
        check = {
            checks++
            if (checkFails) error("storage trouble")
        },
        missing = { missing },
        scope = backgroundScope,
        isVisible = visible,
        time = testScheduler.timeSource,
    ).also {
        it.start()
        runCurrent()
    }

    @Test
    fun `a missing folder is noticed, then confirmed, then found`() = runTest {
        val watch = watch()
        assertEquals(emptyList(), watch.troubles.value)
        missing = listOf(comics)
        advanceTimeBy(61.seconds)
        assertEquals(listOf(Trouble(comics, confirmed = false)), watch.troubles.value)
        // looked at again at once: still the same moment, nothing confirmed
        watch.wake()
        runCurrent()
        assertEquals(listOf(Trouble(comics, confirmed = false)), watch.troubles.value)
        advanceTimeBy(16.seconds)
        assertEquals(listOf(Trouble(comics, confirmed = true)), watch.troubles.value)
        // put back: found at the next look, soon, as one is missing
        missing = emptyList()
        advanceTimeBy(16.seconds)
        assertEquals(emptyList(), watch.troubles.value)
    }

    @Test
    fun `back in front it looks at once, and not at all while away`() = runTest {
        watch()
        assertEquals(1, checks)
        visible.value = false
        advanceTimeBy(600.seconds)
        assertEquals(1, checks)
        visible.value = true
        runCurrent()
        assertEquals(2, checks)
        advanceTimeBy(61.seconds)
        assertEquals(3, checks)
    }

    @Test
    fun `a look that fails doesn't end the watch`() = runTest {
        checkFails = true
        watch()
        advanceTimeBy(121.seconds)
        assertEquals(3, checks)
    }

    /** fork (19 Dec): a folder whose leave to read is gone won't come back by looking again: said at once. */
    @Test
    fun `a folder the app may no longer read is said at once`() = runTest {
        val watch = watch()
        val noLeave = comics.copy(noLeave = true)
        missing = listOf(noLeave)
        watch.wake()
        runCurrent()
        assertEquals(listOf(Trouble(noLeave, confirmed = true)), watch.troubles.value)
    }
}
