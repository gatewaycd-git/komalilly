// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_no_webview
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_old_webview
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_old_webview_other_reader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import snd.komelia.offline.media.isFixedLayout
import snd.komelia.settings.model.EpubReaderType
import snd.komga.client.book.WPPublication
import snd.webview.EmbeddedBrowser

private val logger = KotlinLogging.logger {}

/** The EPUB readers are web pages; with a browser too old for them the page just stayed blank. */
class EpubBrowserException(message: String) : RuntimeException(message)

internal enum class EpubBrowserProblem { MISSING, TOO_OLD }

internal fun epubBrowserProblem(reader: EpubReaderType, browser: EmbeddedBrowser?): EpubBrowserProblem? {
    if (browser == null) return EpubBrowserProblem.MISSING
    val version = browser.version ?: return null
    return EpubBrowserProblem.TOO_OLD.takeIf { version < oldestBrowser(reader) }
}

/** What the readers' scripts and styles need (see their vite builds). */
internal fun oldestBrowser(reader: EpubReaderType): Int = when (reader) {
    EpubReaderType.KOMGA_EPUB -> 107
    EpubReaderType.TTSU_EPUB -> 88
}

/**
 * The reader for a book, [chosen] being the one from Settings: the ッツ reader makes one running text of everything, and
 * of a picture book's pages only their words are left, so those open in the other where this device can run it.
 */
internal suspend fun readerForBook(
    chosen: EpubReaderType,
    browser: EmbeddedBrowser?,
    manifest: suspend () -> WPPublication,
): EpubReaderType {
    if (chosen == EpubReaderType.KOMGA_EPUB) return chosen
    if (epubBrowserProblem(EpubReaderType.KOMGA_EPUB, browser) != null) return chosen
    // not to be had: the reader says what is wrong when it needs it itself
    val fixed = runCatching { manifest().isFixedLayout }
        .onFailure {
            currentCoroutineContext().ensureActive()
            logger.warn(it) { "can't tell whether the book has fixed pages" }
        }
        .getOrDefault(false)
    return if (fixed) EpubReaderType.KOMGA_EPUB else chosen
}

/** The ッツ reader can do with an older one: then that is the quicker way to read the book. */
private fun tooOldMessage(browser: EmbeddedBrowser?): StringResource {
    val otherWorks = epubBrowserProblem(EpubReaderType.TTSU_EPUB, browser) == null
    return if (otherWorks) Res.string.epub_old_webview_other_reader else Res.string.epub_old_webview
}

internal suspend fun checkEpubBrowser(reader: EpubReaderType, browser: EmbeddedBrowser?) {
    when (epubBrowserProblem(reader, browser)) {
        null -> Unit
        EpubBrowserProblem.MISSING -> throw EpubBrowserException(getString(Res.string.epub_no_webview))
        EpubBrowserProblem.TOO_OLD -> throw EpubBrowserException(
            getString(tooOldMessage(browser), oldestBrowser(reader), browser?.version ?: 0)
        )
    }
}
