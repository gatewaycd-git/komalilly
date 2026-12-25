// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.Theme
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the web pages of the EPUB readers are told for their strip of covers. */
class EpubIssuesTest {
    private var onServer = (1..4).map { TestData.book("b$it", number = it.toFloat()) }
    private var trouble: Exception? = null
    private val open = MutableStateFlow<KomeliaBook?>(onServer[1])
    private val opened = mutableListOf<String>()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getBookList") -> suspending(args) {
                trouble?.let { throw it }
                TestData.page(onServer)
            }

            method.name.startsWith("getDefaultThumbnail") ->
                if (args[0].toString() == "b1") byteArrayOf(-1, -40, -1) else null

            else -> error("unexpected ${method.name}")
        }
    }

    private fun TestScope.issues() = EpubIssues(
        issueList = IssueList(
            bookApi, fake<KomgaReadListApi> { _, _ -> null }, BookSiblingsContext.Series, backgroundScope
        ),
        bookApi = bookApi,
        book = open,
        theme = { Theme.LIGHT },
        onOpen = { opened += it.id.value },
    )

    @Test
    fun `the page gets the list, and what to write`() = runTest {
        val strip = assertNotNull(issues().strip())
        assertEquals("b2", strip.current)
        assertEquals(listOf("b1", "b2", "b3", "b4"), strip.issues.map { it.id })
        assertEquals("Open #${onServer[2].metadata.number}", strip.issues[2].open)
        assertEquals(listOf("Not started", "Reading now"), strip.issues.take(2).map { it.state })
        assertEquals(false, strip.isFailed)
        val sent = Json.encodeToString(strip)
        // the names issue-strip.ts reads them by
        listOf("current", "issues", "isFailed", "words", "slider", "retry", "colors", "accent", "onPrimary", "isRead")
            .forEach { assertTrue("\"$it\"" in sent, "$it is missing in $sent") }
        assertTrue("\"accent\":\"#" in sent, sent)
    }

    @Test
    fun `when it can't be had the page is told, and may ask again`() = runTest {
        trouble = IOException("gone")
        val issues = issues()
        assertTrue(assertNotNull(issues.strip()).isFailed)
        trouble = null
        val strip = assertNotNull(issues.strip())
        assertEquals(false, strip.isFailed)
        assertEquals(4, strip.issues.size)
    }

    @Test
    fun `gone on to a book that wasn't there before, the list is asked for again`() = runTest {
        val issues = issues()
        issues.strip()
        val new = TestData.book("b5", number = 5f)
        onServer = onServer + new
        open.value = new
        val strip = assertNotNull(issues.strip())
        assertEquals("b5", strip.current)
        assertEquals(5, strip.issues.size)
    }

    @Test
    fun `only another book of the list is opened`() = runTest {
        val issues = issues()
        issues.strip()
        listOf("b2", "unknown", "b4").forEach { issues.open(KomgaBookId(it)) }
        assertEquals(listOf("b4"), opened)
    }

    @Test
    fun `a cover is an address by itself`() = runTest {
        assertEquals("data:image/jpeg;base64,/9j/", issues().cover(KomgaBookId("b1")))
        assertNull(issues().cover(KomgaBookId("b2")))
    }

    @Test
    fun `nothing without a book`() = runTest {
        open.value = null
        assertNull(issues().strip())
    }
}
