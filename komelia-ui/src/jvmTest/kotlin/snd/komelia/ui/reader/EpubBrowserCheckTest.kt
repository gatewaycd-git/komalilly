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
import snd.webview.chromeVersion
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
    fun theChromeInsideCountsNotWhatTheMakerNumbersIt() {
        val android8 = "Mozilla/5.0 (Linux; Android 8.0.0; Android SDK built for x86_64 Build/OSR1; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/69.0.3497.100 Mobile Safari/537.36"
        assertEquals(69, chromeVersion(android8))
        val huawei = "Mozilla/5.0 (Linux; Android 10; ELS-NX9; HMSCore 6.13) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/114.0.5735.196 HuaweiBrowser/15.0.4.326 Mobile Safari/537.36"
        assertEquals(114, chromeVersion(huawei))
        assertEquals(null, chromeVersion("something else"))
        assertEquals(null, epubBrowserProblem(TTSU_EPUB, EmbeddedBrowser(chromeVersion("something else"))))
    }

    @Test
    fun itIsSaidInTheAppsOwnWords() = runBlocking {
        val old = assertFailsWith<EpubBrowserException> { checkEpubBrowser(TTSU_EPUB, EmbeddedBrowser(69)) }
        assertTrue("88" in old.message!! && "69" in old.message!!, old.message)
        assertEquals(ErrorKind.OWN_WORDS, errorKind(old))
        checkEpubBrowser(TTSU_EPUB, EmbeddedBrowser(133))
    }
}
