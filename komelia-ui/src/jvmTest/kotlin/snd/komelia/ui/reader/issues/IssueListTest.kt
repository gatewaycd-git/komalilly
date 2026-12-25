// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.readlist.KomgaReadListId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

/** Which issues the reader's strip of covers offers. */
@OptIn(ExperimentalCoroutinesApi::class)
class IssueListTest {
    private var onServer = (1..6).map { TestData.book("b$it", number = it.toFloat()) }
    private var trouble: Exception? = null
    private val asked = mutableListOf<String>()
    private val time = TestTimeSource()

    private fun answer(args: Array<Any?>, what: String) = suspending(args) {
        asked += what
        trouble?.let { throw it }
        TestData.page(onServer)
    }

    private fun TestScope.list(context: BookSiblingsContext = BookSiblingsContext.Series) = IssueList(
        bookApi = fake<KomgaBookApi> { method, args ->
            if (method.name.startsWith("getBookList")) answer(args, "series") else null
        },
        readListApi = fake<KomgaReadListApi> { method, args ->
            if (method.name.startsWith("getBooksForReadList")) answer(args, "read list ${args[0]}") else null
        },
        context = context,
        scope = backgroundScope,
        time = time,
    )

    private fun IssueList.ids() = issues.value.map { it.id.value }

    @Test
    fun `the neighbours are there at once, and the whole series after`() = runTest {
        val list = list()
        list.open(onServer[2], onServer.subList(1, 4))
        assertEquals(listOf("b2", "b3", "b4"), list.ids())
        runCurrent()
        assertEquals(listOf("b1", "b2", "b3", "b4", "b5", "b6"), list.ids())
        assertEquals(listOf("series"), asked)
    }

    @Test
    fun `opened from a read list it is that list`() = runTest {
        val list = list(BookSiblingsContext.ReadList(KomgaReadListId("r1")))
        list.open(onServer[2])
        runCurrent()
        assertEquals(6, list.issues.value.size)
        assertEquals(listOf("read list r1"), asked)
    }

    @Test
    fun `it is asked for again only after a while`() = runTest {
        val list = list()
        list.open(onServer[2])
        runCurrent()
        // read on in the reader: the same series
        list.open(onServer[3])
        runCurrent()
        assertEquals(1, asked.size)
        onServer = onServer + TestData.book("b7", number = 7f)
        time += 6.minutes
        list.open(onServer[3])
        assertEquals(6, list.issues.value.size, "those known stay until then")
        runCurrent()
        assertEquals(7, list.issues.value.size)
    }

    @Test
    fun `an issue whose file is nowhere is left out, unless it is the one on screen`() = runTest {
        onServer = listOf(
            onServer[0].copy(remoteFileUnavailable = true),
            onServer[1],
            onServer[2].copy(remoteFileUnavailable = true, downloaded = true),
            onServer[3].copy(remoteFileUnavailable = true),
        )
        val list = list()
        list.open(onServer[3])
        runCurrent()
        assertEquals(listOf("b2", "b3", "b4"), list.ids())
    }

    @Test
    fun `there is no strip for a book by itself`() = runTest {
        val alone = list()
        val oneshot = onServer[0].let { it.copy(oneshot = true) }
        alone.open(oneshot)
        runCurrent()
        assertEquals(emptyList(), asked, "nothing to ask")

        onServer = onServer.take(1)
        val only = list()
        only.open(onServer[0], onServer)
        assertEquals(emptyList(), only.ids())
        runCurrent()
        assertEquals(emptyList(), only.ids())
        assertFalse(only.failed.value)
    }

    @Test
    fun `when they can't be had, that is said, and it can be tried again`() = runTest {
        trouble = IOException("gone")
        val list = list()
        list.open(onServer[2], onServer.subList(1, 4))
        runCurrent()
        assertTrue(list.failed.value)
        assertEquals(listOf("b2", "b3", "b4"), list.ids(), "the neighbours can be gone to")

        trouble = null
        list.open(onServer[2], onServer.subList(1, 4))
        runCurrent()
        assertFalse(list.failed.value)
        assertEquals(6, list.issues.value.size)

        trouble = IOException("gone again")
        time += 6.minutes
        list.open(onServer[2])
        runCurrent()
        assertFalse(list.failed.value, "those from before are still good")
        assertEquals(6, list.issues.value.size)
    }

    @Test
    fun `what is said of an issue`() {
        val now = KomgaBookId("now")
        fun left(at: Int, completed: Boolean = false) =
            TestData.book("b", progress = at to "2026-01-02T03:04:05Z", completed = completed)

        fun KomeliaBook.asEpub() = copy(media = media.copy(mediaProfile = MediaProfile.EPUB))
        assertEquals(IssuePlace.NotStarted, placeIn(TestData.book("b"), now))
        assertEquals(IssuePlace.Page(4, 10), placeIn(left(4), now))
        assertEquals(IssuePlace.Percent(40), placeIn(left(4).asEpub(), now))
        assertEquals(IssuePlace.Read, placeIn(left(10, completed = true), now))
        assertEquals(IssuePlace.Now, placeIn(TestData.book("now"), now))
        // this reader was on another page of it since
        assertEquals(IssuePlace.Page(7, 10), placeIn(left(4), now, turnedTo = 7))
        assertEquals(IssuePlace.Read, placeIn(left(4), now, turnedTo = 10))
        assertEquals(IssuePlace.Page(2, 10), placeIn(left(10, completed = true), now, turnedTo = 2))
        assertEquals(listOf(0f, 0.4f, 1f, 0.7f), listOf(
            partRead(TestData.book("b")), partRead(left(4)), partRead(left(10, completed = true)), partRead(left(4), 7),
        ))
    }
}
