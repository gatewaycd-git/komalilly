// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_no_webview
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_old_webview
import org.jetbrains.compose.resources.getString
import snd.komelia.settings.model.EpubReaderType
import snd.webview.EmbeddedBrowser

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

internal suspend fun checkEpubBrowser(reader: EpubReaderType, browser: EmbeddedBrowser?) {
    when (epubBrowserProblem(reader, browser)) {
        null -> Unit
        EpubBrowserProblem.MISSING -> throw EpubBrowserException(getString(Res.string.epub_no_webview))
        EpubBrowserProblem.TOO_OLD -> throw EpubBrowserException(
            getString(Res.string.epub_old_webview, oldestBrowser(reader), browser?.version ?: 0)
        )
    }
}
