// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import kotlinx.coroutines.runBlocking
import snd.komelia.api.RemoteReferentialApi
import snd.komga.client.KomgaClientFactory
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The filter and suggestion lookups against a stand-in Komga: the /api/v2 ones (Komga 1.26.0+) by default, the
 * /api/v1 ones (removed in Komga 2.0) when switched off, and the fall-back when the server is older than 1.26.0.
 */
class LookupsIntegrationTest {
    private val komga = FakeKomga()
    private val clients = KomgaClientFactory.Builder()
        .ktor(HttpClient(OkHttp) { expectSuccess = true })
        .baseUrl { komga.url }
        .build()
    private var useNew = true
    private var oldServerNotices = 0
    private var address = "http://one"
    private val api = RemoteReferentialApi(
        referentialClient = clients.referentialClient(),
        ktor = clients.ktor(),
        useNewLookups = { useNew },
        serverUrl = { address },
        onOldServer = { oldServerNotices++ },
    )

    @AfterTest
    fun stop() = komga.close()

    /** Every lookup the app makes, with what the stand-in server holds for it. */
    private suspend fun allLookups(): Map<String, List<String>> = mapOf(
        "genres" to api.getGenres(),
        "tags" to api.getTags(),
        "bookTags" to api.getBookTags(),
        "seriesTags" to api.getSeriesTags(),
        "publishers" to api.getPublishers(),
        "languages" to api.getLanguages(),
        "ageRatings" to api.getAgeRatings(),
        "sharingLabels" to api.getSharingLabels(),
        "releaseDates" to api.getSeriesReleaseDates(),
        "authorNames" to api.getAuthorsNames(),
        "authorRoles" to api.getAuthorsRoles(),
    )

    private val expected = mapOf(
        "genres" to listOf("Crime", "Horror"),
        "tags" to listOf("noir", "southern"),
        "bookTags" to listOf("noir", "southern"),
        "seriesTags" to listOf("noir", "southern"),
        "publishers" to listOf("Image"),
        "languages" to listOf("en"),
        "ageRatings" to listOf("13", "18"),
        "sharingLabels" to listOf("kids"),
        "releaseDates" to listOf("2014", "2022"),
        "authorNames" to listOf("Jason Aaron"),
        "authorRoles" to listOf("writer"),
    )

    private fun lookupRequests() = komga.requests.map { it.substringAfter(' ') }

    @Test
    fun newLookupsAreUsedByDefaultAndWorkOnKomga2() = runBlocking {
        komga.hasOldLookups = false // Komga 2.0

        assertEquals(expected, allLookups())
        assertTrue(lookupRequests().all { it.startsWith("/api/v2/") }, "only v2 calls: ${lookupRequests()}")
        assertEquals(0, oldServerNotices)
    }

    @Test
    fun switchedOffOnlyTheOldLookupsAreUsed() = runBlocking {
        useNew = false
        komga.hasNewLookups = false // older than 1.26.0

        assertEquals(expected, allLookups())
        assertTrue(lookupRequests().all { it.startsWith("/api/v1/") }, "only v1 calls: ${lookupRequests()}")
        assertEquals(0, oldServerNotices)
    }

    @Test
    fun anOlderServerFallsBackToTheOldLookupsAndSaysSoOnce() = runBlocking {
        komga.hasNewLookups = false // older than 1.26.0, switch left on

        assertEquals(expected, allLookups())
        assertEquals(1, oldServerNotices, "one notice, not one per lookup")
        // asked for v2 once, got "not found", and did not ask again
        assertEquals(1, lookupRequests().count { it.startsWith("/api/v2/") })
    }

    /** The setting is for all servers: off for an old one, a Komga 2.0 beside it still has to work. */
    @Test
    fun switchedOffAKomga2WithoutTheOldLookupsIsAskedTheNewOnes() = runBlocking {
        useNew = false
        komga.hasOldLookups = false

        assertEquals(expected, allLookups())
        assertEquals(0, oldServerNotices, "it isn't old")
        assertEquals(1, lookupRequests().count { it.startsWith("/api/v1/") }, "asked for v1 once")
    }

    @Test
    fun whatOneServerLacksSaysNothingAboutTheNextOneShown() = runBlocking {
        komga.hasNewLookups = false
        api.getGenres()
        address = "http://two"
        komga.hasNewLookups = true
        komga.hasOldLookups = false

        assertEquals(expected, allLookups())
    }

    @Test
    fun anUpgradedServerOrASwitchFlippedBothWaysKeepsWorking() = runBlocking {
        komga.hasNewLookups = false
        api.getGenres()
        useNew = false
        api.getGenres()
        useNew = true
        assertEquals(expected, allLookups())
        assertEquals(1, oldServerNotices)
    }

    @Test
    fun otherFailuresAreNotMistakenForAnOldServer() = runBlocking {
        komga.failWith = { path -> if (path == "/api/v2/genres") 500 else null }

        assertFailsWith<Exception> { api.getGenres() }
        assertEquals(0, oldServerNotices)
        assertTrue(lookupRequests().none { it.startsWith("/api/v1/") }, "no fall-back on a server error")
    }

    @Test
    fun aServerWithNeitherSetOfLookupsFailsInsteadOfReturningNothing() = runBlocking {
        komga.hasNewLookups = false
        komga.hasOldLookups = false

        assertFailsWith<ClientRequestException> { api.getGenres() }
        Unit
    }

    @Test
    fun theNewLookupsCarryTheSameScopeAsTheOldOnes() = runBlocking {
        val library = KomgaLibraryId("lib1")
        api.getGenres(listOf(library), KomgaCollectionId("col1"))
        api.getTags(listOf(library))
        api.getBookTags(KomgaSeriesId("s1"), KomgaReadListId("r1"), listOf(library))
        api.getSeriesTags(library, KomgaCollectionId("col1"))
        api.getAuthorsNames("aaron")

        fun query(index: Int) = komga.requestsWithQuery[index].substringAfter('?').split('&').toSet()
        assertEquals(setOf("unpaged=true", "library_id=lib1", "collection_id=col1"), query(0))
        assertEquals(setOf("unpaged=true", "library_id=lib1", "include=BOTH"), query(1))
        assertEquals(
            setOf("unpaged=true", "library_id=lib1", "series_id=s1", "readlist_id=r1", "include=BOOK"),
            query(2),
        )
        assertEquals(setOf("unpaged=true", "library_id=lib1", "collection_id=col1", "include=SERIES"), query(3))
        assertEquals(setOf("unpaged=true", "search=aaron"), query(4))
    }
}
