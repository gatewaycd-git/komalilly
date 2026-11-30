// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import snd.komelia.api.RemoteSeriesApi
import snd.komga.client.KomgaClientFactory
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesSearch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The A-Z strip's numbers: one request where there were 27, with the list's own search. */
class LetterCountsTest {
    private val komga = FakeKomga()
    private val clients = KomgaClientFactory.Builder()
        .ktor(HttpClient(OkHttp) { expectSuccess = true })
        .baseUrl { komga.url }
        .build()
    private val api = RemoteSeriesApi(clients.seriesClient(), flowOf(null), clients.ktor())
    private val search = KomgaSeriesSearch(
        allOfSeries { library { isEqualTo(KomgaLibraryId("lib1")) } }.toSeriesCondition(), "word",
    )

    init {
        val library = komga.library("lib1", "Comics")
        listOf("Bone", "batman", "Saga", "1984").forEach { komga.series(it, library, it) }
    }

    @AfterTest
    fun stop() = komga.close()

    @Test
    fun allLettersComeInOneRequestWithTheListsSearch() = runBlocking {
        assertEquals(mapOf("b" to 2, "s" to 1, "1" to 1), api.getFirstCharacterCounts(search))
        assertEquals(listOf("POST /api/v1/series/list/alphabetical-groups"), komga.requests.toList())
        val sent = komga.letterSearches.single()
        assertTrue("lib1" in sent && "word" in sent, sent)
    }

    @Test
    fun aServerWithoutItIsCountedLetterByLetter() = runBlocking {
        komga.hasLetterCounts = false
        assertNull(api.getFirstCharacterCounts(search))
    }

    @Test
    fun anErrorOrAnotherAnswerThanCountsIsCountedLetterByLetterToo() = runBlocking {
        komga.failWith = { path -> if (path.endsWith("alphabetical-groups")) 500 else null }
        assertNull(api.getFirstCharacterCounts(search))
        komga.failWith = { path -> if (path.endsWith("alphabetical-groups")) 200 else null }
        assertNull(api.getFirstCharacterCounts(search), "not a list of counts")
    }

    @Test
    fun aServerThatIsAwayIsNotAsked27MoreTimes() = runBlocking<Unit> {
        komga.switchOff()
        assertFailsWith<Exception> { api.getFirstCharacterCounts(search) }
    }
}
