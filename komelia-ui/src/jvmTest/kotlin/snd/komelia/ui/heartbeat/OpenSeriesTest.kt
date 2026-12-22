// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A tap on a series: it opens whatever becomes of its card meanwhile. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenSeriesTest {
    private val lookup = CompletableDeferred<Unit>()
    private val books = fake<OfflineBookRepository> { _, args ->
        suspending(args) {
            lookup.await()
            emptyList<Any>()
        }
    }
    private var opened = 0

    private fun TestScope.availability(offline: Boolean): ServerAvailability {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return ServerAvailability(null, MutableStateFlow(offline), books, backgroundScope)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `with the server there it opens in the tap itself, so nothing can come between`() = runTest {
        availability(offline = false).openSeries(KomgaSeriesId("s1"), unreachable = false) { opened++ }

        assertEquals(1, opened, "opened before anything else ran")
    }

    @Test
    fun `with nothing downloaded and the server gone it says so instead`() = runTest {
        val availability = availability(offline = false)

        availability.openSeries(KomgaSeriesId("s1"), unreachable = true) { opened++ }
        testScheduler.runCurrent()
        assertNull(availability.blocked, "still looking")
        lookup.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(UnavailableItem.SERIES, availability.blocked)
        assertEquals(0, opened)
    }

    @Test
    fun `offline what is downloaded is looked up too`() = runTest {
        val availability = availability(offline = true)
        lookup.complete(Unit)

        availability.openSeries(KomgaSeriesId("s1"), unreachable = false) { opened++ }
        testScheduler.runCurrent()
        advanceUntilIdle()

        assertEquals(UnavailableItem.SERIES, availability.blocked)
    }
}
