// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import kotlinx.coroutines.runBlocking
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.settings.model.EpubReaderType
import snd.komelia.settings.model.EpubReaderType.KOMGA_EPUB
import snd.komelia.settings.model.EpubReaderType.TTSU_EPUB
import snd.komelia.ui.reader.epub.EpubBrowserException
import snd.komelia.ui.reader.epub.EpubBrowserProblem.MISSING
import snd.komelia.ui.reader.epub.EpubBrowserProblem.TOO_OLD
import snd.komelia.ui.reader.epub.checkEpubBrowser
import snd.komelia.ui.reader.epub.epubBrowserProblem
import snd.webview.EmbeddedBrowser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Android 8's own WebView (69) showed a blank page instead of the book. */
class EpubBrowserCheckTest {
    @Test
    fun whatEachReaderNeeds() {
        assertEquals(TOO_OLD, epubBrowserProblem(TTSU_EPUB, EmbeddedBrowser(69)))
        assertEquals(TOO_OLD, epubBrowserProblem(KOMGA_EPUB, EmbeddedBrowser(69)))
        assertEquals(null, epubBrowserProblem(TTSU_EPUB, EmbeddedBrowser(90)))
        assertEquals(TOO_OLD, epubBrowserProblem(KOMGA_EPUB, EmbeddedBrowser(90)))
        for (reader in EpubReaderType.entries) {
            assertEquals(null, epubBrowserProblem(reader, EmbeddedBrowser(133)))
            assertEquals(null, epubBrowserProblem(reader, EmbeddedBrowser(null)), "not known: try")
            assertEquals(MISSING, epubBrowserProblem(reader, null))
        }
    }

    @Test
    fun itIsSaidInTheAppsOwnWords() = runBlocking {
        val old = assertFailsWith<EpubBrowserException> { checkEpubBrowser(TTSU_EPUB, EmbeddedBrowser(69)) }
        assertTrue("88" in old.message!! && "69" in old.message!!, old.message)
        assertEquals(ErrorKind.OWN_WORDS, errorKind(old))
        checkEpubBrowser(TTSU_EPUB, EmbeddedBrowser(133))
    }
}
