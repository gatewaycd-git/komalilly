// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.memory.MemoryCache
import coil3.request.Options
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import snd.komelia.KomgaAuthenticationState
import snd.komelia.ManagedKomgaEvents
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.coil.BookDefaultThumbnailRequest
import snd.komelia.image.coil.BookPageThumbnailRequest
import snd.komelia.image.coil.BookThumbnailRequest
import snd.komelia.image.coil.CoilAwareDecoder
import snd.komelia.image.coil.CollectionDefaultThumbnailRequest
import snd.komelia.image.coil.CollectionThumbnailRequest
import snd.komelia.image.coil.KomeliaFetcherFactory
import snd.komelia.image.coil.ReadListDefaultThumbnailRequest
import snd.komelia.image.coil.ReadListThumbnailRequest
import snd.komelia.image.coil.SeriesDefaultThumbnailRequest
import snd.komelia.image.coil.SeriesThumbnailRequest
import snd.komelia.komga.api.KomgaApi
import snd.komf.client.KomfMangaBakaClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaSSESession
import snd.komga.client.user.KomgaUser
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** What the server tells while the app is open, and which picture each kind of cover asks for. */
class LiveEventsAndCoversTest {
    private val user: KomgaUser = Json.decodeFromString(
        """{"id":"u","email":"u@example.org","roles":["ADMIN"],"sharedAllLibraries":true,"sharedLibrariesIds":[],
        "labelsAllow":[],"labelsExclude":[]}"""
    )

    private inner class Session : KomgaSSESession {
        override val incoming = MutableSharedFlow<KomgaEvent>()
        val cancelled = AtomicInteger()
        override fun cancel() {
            cancelled.incrementAndGet()
        }
    }

    private val sessions = ConcurrentLinkedQueue<Session>()
    private val api = fake<KomgaApi> { method, args ->
        check(method.name == "createSSESession") { method.name }
        suspending(args) { Session().also { sessions += it } }
    }
    private val auth = KomgaAuthenticationState(
        MutableStateFlow(fake()), MutableStateFlow(fake()), MutableStateFlow(null), MutableStateFlow("http://komga"),
    )
    private val forgotten = ConcurrentLinkedQueue<String>()
    private val covers = fake<MemoryCache> { method, args ->
        if (method.name == "remove") forgotten += (args[0] as MemoryCache.Key).key
        false
    }
    private val events = ManagedKomgaEvents(MutableStateFlow(api), auth, covers)

    private suspend fun until(what: String, condition: () -> Boolean) {
        withTimeoutOrNull(5.seconds) { while (!condition()) delay(5) }
        check(condition()) { "not in time: $what" }
    }

    private suspend fun Session.says(event: KomgaEvent): Set<String> = coroutineScope {
        forgotten.clear()
        until("listened to") { incoming.subscriptionCount.value == 1 }
        val passedOn = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5.seconds) { events.events.first() } }
        incoming.emit(event)
        assertEquals(event, passedOn.await())
        forgotten.toSet()
    }

    @Test
    fun `a changed cover is drawn anew, a book's its series' too`() = runBlocking {
        auth.setStateValues(user, emptyList())
        until("signed in") { sessions.size == 1 }
        val komga = sessions.single()
        val book = KomgaBookId("b")
        val series = KomgaSeriesId("s")
        val list = KomgaReadListId("r")
        val collection = KomgaCollectionId("c")
        assertEquals(setOf("b", "s"), komga.says(KomgaEvent.ThumbnailBookAdded(book, series, true)))
        assertEquals(setOf("b", "s"), komga.says(KomgaEvent.ThumbnailBookDeleted(book, series, true)))
        assertEquals(setOf("s"), komga.says(KomgaEvent.ThumbnailSeriesAdded(series, true)))
        assertEquals(setOf("s"), komga.says(KomgaEvent.ThumbnailSeriesDeleted(series, true)))
        assertEquals(setOf("r"), komga.says(KomgaEvent.ThumbnailReadListAdded(list, true)))
        assertEquals(setOf("c"), komga.says(KomgaEvent.ThumbnailSeriesCollectionAdded(collection, true)))
        assertEquals(emptySet(), komga.says(KomgaEvent.SeriesChanged(series, KomgaLibraryId("l"))))
    }

    /** Komga 1.23 says a read list or collection changed before that can be read (24 Dec: a new name wasn't shown). */
    @Test
    fun `what happens to read lists and collections is told a little later, all else at once`() = runBlocking {
        auth.setStateValues(user, emptyList())
        until("signed in") { sessions.size == 1 }
        val komga = sessions.single()
        until("listened to") { komga.incoming.subscriptionCount.value == 1 }
        val told = ConcurrentLinkedQueue<Pair<KomgaEvent, Long>>()
        val start = System.nanoTime()
        val screen = launch(start = CoroutineStart.UNDISPATCHED) {
            events.events.collect { told += it to (System.nanoTime() - start) / 1_000_000 }
        }
        val list = KomgaEvent.ReadListChanged(KomgaReadListId("r"), emptyList())
        val collection = KomgaEvent.CollectionChanged(KomgaCollectionId("c"), emptyList())
        val book = KomgaEvent.BookChanged(KomgaBookId("b"), KomgaSeriesId("s"), KomgaLibraryId("l"))
        listOf(list, collection, book).forEach { komga.incoming.emit(it) }
        until("all told") { told.size == 3 }
        screen.cancel()
        assertEquals(book, told.first().first)
        assertEquals(setOf(list, collection), told.drop(1).map { it.first }.toSet())
        assertTrue(told.drop(1).all { (_, after) -> after >= 400 }, "$told")
    }

    @Test
    fun `signed out it no longer listens, signed in again it does`() = runBlocking {
        auth.setStateValues(user, emptyList())
        until("signed in") { sessions.size == 1 }
        auth.reset()
        until("ended") { sessions.first().cancelled.get() > 0 }
        until("not listened to") { sessions.first().incoming.subscriptionCount.value == 0 }
        auth.setStateValues(user, emptyList())
        until("signed in again") { sessions.size == 2 }
        val changed = KomgaEvent.BookChanged(KomgaBookId("b"), KomgaSeriesId("s"), KomgaLibraryId("l"))
        assertEquals(emptySet(), sessions.last().says(changed))
    }

    @Test
    fun `each kind of cover asks for its own picture`() = runBlocking {
        val asked = mutableListOf<String>()
        val server = fake<KomgaApi> { method, _ ->
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(method.returnType)) { _, call, args ->
                asked += "${method.name.removePrefix("get")}.${call.name.substringBefore('-')}" +
                    args.dropLast(1).joinToString(",", "(", ")")
                null
            }
        }
        val factory = KomeliaFetcherFactory(
            MutableStateFlow(server), unused<KomfMangaBakaClient>(), CoilAwareDecoder(fake<KomeliaImageDecoder>()),
        )
        val cover = KomgaThumbnailId("t")
        val wanted = listOf(
            BookDefaultThumbnailRequest(KomgaBookId("b")) to "BookApi.getDefaultThumbnail(b)",
            BookThumbnailRequest(KomgaBookId("b"), cover) to "BookApi.getThumbnail(b,t)",
            BookPageThumbnailRequest(KomgaBookId("b"), 3) to "BookApi.getPageThumbnail(b,3)",
            SeriesDefaultThumbnailRequest(KomgaSeriesId("s")) to "SeriesApi.getDefaultThumbnail(s)",
            SeriesThumbnailRequest(KomgaSeriesId("s"), cover) to "SeriesApi.getThumbnail(s,t)",
            ReadListDefaultThumbnailRequest(KomgaReadListId("r")) to "ReadListApi.getDefaultThumbnail(r)",
            ReadListThumbnailRequest(KomgaReadListId("r"), cover) to "ReadListApi.getThumbnail(r,t)",
            CollectionDefaultThumbnailRequest(KomgaCollectionId("c")) to "CollectionsApi.getDefaultThumbnail(c)",
            CollectionThumbnailRequest(KomgaCollectionId("c"), cover) to "CollectionsApi.getThumbnail(c,t)",
        )
        val options = Options(PlatformContext.INSTANCE)
        for ((request, _) in wanted) {
            val fetcher = checkNotNull(factory.create(request, options, fake<ImageLoader>())) { "$request" }
            assertNull(fetcher.fetch(), "no cover there: none is shown")
        }
        assertEquals(wanted.map { it.second }, asked)
        assertNull(factory.create("something else", options, fake<ImageLoader>()))
    }

    /** One that is handed over but never called. */
    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> unused(): T = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let {
        it.isAccessible = true
        val unsafe = it.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, T::class.java) as T
    }
}
