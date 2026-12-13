// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.remembered

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import snd.komelia.KomgaAuthenticationState
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.remembered.RememberedHero
import snd.komelia.remembered.RememberedHome
import snd.komelia.remembered.RememberedShelf
import snd.komelia.remembered.RememberedSignInCheck
import snd.komelia.remembered.RememberedStart
import snd.komelia.remembered.isFor
import snd.komelia.ui.home.edit.getDefaultFilters
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.refusedSignIn
import snd.komelia.ui.vm.TestData.book
import snd.komelia.ui.vm.TestData.library
import snd.komelia.ui.vm.TestData.series
import snd.komga.client.user.KomgaUser
import java.io.File
import java.net.ConnectException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

/**
 * What the app opens with before the server answers: the account, the libraries and Home kept from the last time, and
 * the check that asks the server for them afterwards.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RememberedStartTest {
    private val folder: File = Files.createTempDirectory("remembered").toFile()
    private val file = File(folder, "remembered-start.json")
    private fun store() = RememberedStart(Path(file.absolutePath), EmptyCoroutineContext)

    private val home = "https://komga.home"

    private fun user(id: String): KomgaUser = Json.decodeFromString(
        """{"id":"$id","email":"$id@example.org","roles":["USER"],"sharedAllLibraries":true,"sharedLibrariesIds":[],
        "labelsAllow":[],"labelsExclude":[],"ageRestriction":null}"""
    )

    private val deck = BooksHomeScreenFilter.OnDeck(order = 1, label = "Keep reading", pageSize = 20)
    private val added = SeriesHomeScreenFilter.RecentlyAdded(order = 2, label = "Recently added", pageSize = 20)
    private fun homeShowing(vararg books: String) = RememberedHome(
        shelves = listOf(
            RememberedShelf(deck, books = books.map { book(it) }),
            RememberedShelf(added, series = listOf(series("s1"))),
        ),
        hero = RememberedHero(book("read1"), listOf(book("read2"))),
    )

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    // --- the file

    @Test
    fun `an account, its libraries and Home are there again after a restart`() = runTest {
        store().apply {
            rememberSignIn(home, user("ann"), listOf(library("l1"), library("l2")))
            rememberHome(home, "", homeShowing("b1", "b2"))
        }

        val again = store()

        val server = assertNotNull(again.server(home))
        assertEquals("ann", server.user.id.value)
        assertEquals(listOf("l1", "l2"), server.libraries.map { it.id.value })
        val kept = assertNotNull(again.home(home, ""))
        assertEquals(listOf("b1", "b2"), kept.shelves[0].books?.map { it.id.value })
        assertEquals(listOf("s1"), kept.shelves[1].series?.map { it.id.value })
        assertEquals(deck, kept.shelves[0].filter)
        assertEquals("read2", kept.hero?.upNext?.single()?.id?.value)
    }

    @Test
    fun `a file that can't be read counts as nothing kept, and the next answer writes it again`() = runTest {
        file.writeText("{ this is not what the app wrote")

        val store = store()

        assertNull(store.server(home))
        store.rememberSignIn(home, user("ann"), emptyList())
        assertEquals("ann", store().server(home)?.user?.id?.value)
    }

    @Test
    fun `a file from a later version of the app isn't read`() = runTest {
        file.writeText("""{"version":99,"servers":{}}""")

        assertNull(store().server(home))
    }

    @Test
    fun `Home is kept only for a server signed in to`() = runTest {
        val store = store()

        store.rememberHome(home, "", homeShowing("b1"))

        assertNull(store.home(home, ""))
        assertFalse(file.exists(), "nothing written")
    }

    @Test
    fun `each choice of libraries has its own Home, the ones opened last kept`() = runTest {
        val store = store()
        store.rememberSignIn(home, user("ann"), emptyList())

        listOf("a", "b", "c", "d", "e").forEach { store.rememberHome(home, it, homeShowing("book-$it")) }

        assertNull(store().home(home, "a"), "the oldest gives way")
        assertEquals(listOf("book-e"), store().home(home, "e")?.shelves?.first()?.books?.map { it.id.value })
        assertNotNull(store().home(home, "b"))
    }

    @Test
    fun `another account at the same address doesn't open with the first one's Home`() = runTest {
        val store = store()
        store.rememberSignIn(home, user("ann"), emptyList())
        store.rememberHome(home, "", homeShowing("b1"))

        store.rememberSignIn(home, user("bob"), emptyList())

        assertNull(store().home(home, ""))
        assertEquals("bob", store().server(home)?.user?.id?.value)
    }

    @Test
    fun `signing out forgets that server, and only that one`() = runTest {
        val store = store()
        store.rememberSignIn(home, user("ann"), emptyList())
        store.rememberSignIn("https://friend.example", user("cat"), emptyList())

        store.forget(home)

        assertNull(store().server(home))
        assertNotNull(store().server("https://friend.example"))
    }

    @Test
    fun `an item that can't be written is left out, and the rest is kept`() = runTest {
        // as libraries from the device came: a missing value where one must be (an old reading bug)
        @Suppress("UNCHECKED_CAST")
        val broken = library("bad").copy(scanDirectoryExclusions = listOf<String?>(null) as List<String>)
        val store = store()

        store.rememberSignIn(home, user("ann"), listOf(library("l1"), broken))

        assertEquals(listOf("l1"), store().server(home)?.libraries?.map { it.id.value })
    }

    @Test
    fun `a series with no reading direction is kept and reads back`() = runTest {
        // the field may be empty, but the client's reader for it takes no empty value
        val plain = series("s1").let { it.copy(metadata = it.metadata.copy(readingDirection = null)) }
        store().apply {
            rememberSignIn(home, user("ann"), emptyList())
            rememberHome(home, "", RememberedHome(shelves = listOf(RememberedShelf(added, series = listOf(plain)))))
        }

        val kept = assertNotNull(store().home(home, ""), "the file reads back")
        assertEquals(plain, kept.shelves.single().series?.single())
    }

    @Test
    fun `every one of Home's default rows finds what was kept for it`() = runTest {
        // the custom rows hold search conditions, which don't compare equal once read back
        val rows = getDefaultFilters()
        store().apply {
            rememberSignIn(home, user("ann"), emptyList())
            val shelves = rows.map { RememberedShelf(it, books = listOf(book("b"))) }
            rememberHome(home, "", RememberedHome(shelves = shelves))
        }

        val kept = assertNotNull(store().home(home, "")).shelves

        rows.forEach { row -> assertTrue(kept.any { it.isFor(row) }, "nothing found for ${row.label}") }
        assertFalse(kept.single { it.isFor(rows[0]) }.isFor(rows[1]), "one row doesn't take another's")
    }

    @Test
    fun `nothing is kept without a file (the web app)`() = runTest {
        val store = RememberedStart(null)

        store.rememberSignIn(home, user("ann"), emptyList())

        assertNull(store.server(home))
    }

    // --- the check after opening with what was kept

    private var answer: () -> KomgaUser = { throw ConnectException("no answer") }
    private var asked = 0
    private val userApi = fake<KomgaUserApi> { method, args ->
        when (method.name) {
            "getMe" -> suspending(args) {
                asked++
                answer()
            }
            else -> error("unexpected ${method.name}")
        }
    }
    private val libraryApi = fake<KomgaLibraryApi> { method, args ->
        when (method.name) {
            "getLibraries" -> suspending(args) { listOf(library("l1"), library("new")) }
            else -> error("unexpected ${method.name}")
        }
    }
    private val serverUrl = MutableStateFlow(home)
    private val auth = KomgaAuthenticationState(
        MutableStateFlow(userApi), MutableStateFlow(libraryApi), MutableStateFlow(null), serverUrl
    )
    private val serverAnswers = MutableStateFlow<Boolean?>(null)

    private fun check(store: RememberedStart) =
        RememberedSignInCheck(auth, store, serverUrl = { home }, serverAnswers = serverAnswers)

    @Test
    fun `the server's answer replaces what the app opened with and is kept`() = runTest {
        val store = store()
        auth.setRememberedValues(user("ann"), listOf(library("l1")))
        answer = { user("ann") }

        check(store).run()

        assertFalse(auth.unconfirmed.value)
        assertEquals(listOf("l1", "new"), auth.allLibraries.value.map { it.id.value })
        assertEquals(listOf("l1", "new"), store().server(home)?.libraries?.map { it.id.value })
    }

    @Test
    fun `the libraries known are this server's, without those removed since`() = runTest {
        auth.setRememberedValues(user("ann"), listOf(library("l1"), library("l2")))
        assertEquals(listOf("l1", "l2"), auth.knownLibraries().map { it.id.value })

        auth.libraryRemoved(KomgaLibraryId("l1"))
        assertEquals(listOf("l2"), auth.knownLibraries().map { it.id.value })

        // listed again by the server: only the device's copy of it was removed
        auth.refreshLibraries()
        assertEquals(listOf("l1", "new"), auth.knownLibraries().map { it.id.value })

        serverUrl.value = "http://another.example"
        assertEquals(emptyList(), auth.knownLibraries(), "signing in to another server")
    }

    @Test
    fun `a server that doesn't answer is asked again once the server check hears from it`() = runTest {
        auth.setRememberedValues(user("ann"), listOf(library("l1")))
        val running = backgroundScope.launch { check(store()).run() }

        advanceTimeBy(60.seconds)
        assertEquals(1, asked, "not asked again while the server check hears nothing")
        assertTrue(auth.unconfirmed.value)

        answer = { user("ann") }
        serverAnswers.value = true
        // work in backgroundScope doesn't count for advanceUntilIdle; it runs with what's due now
        runCurrent()

        assertEquals(2, asked)
        assertFalse(auth.unconfirmed.value)
        assertTrue(running.isCompleted)
    }

    @Test
    fun `a refused sign-in isn't asked again (the server check asks to sign in again)`() = runTest {
        auth.setRememberedValues(user("ann"), listOf(library("l1")))
        answer = { throw refused() }

        check(store()).run()

        assertEquals(1, asked)
        assertEquals(listOf("l1"), auth.allLibraries.value.map { it.id.value }, "what it opened with stays")
    }

    @Test
    fun `an answer after the app went on without it changes nothing`() = runTest {
        val store = store()
        auth.setRememberedValues(user("ann"), listOf(library("l1")))
        answer = {
            // the app went to the downloads meanwhile (the offline account signed in)
            auth.setStateValues(user("offline"), emptyList())
            user("ann")
        }

        check(store).run()

        assertEquals("offline", auth.authenticatedUser.value?.id?.value)
        assertNull(store().server(home), "not kept: it wasn't used")
    }

    private fun refused(): Throwable = refusedSignIn
}
