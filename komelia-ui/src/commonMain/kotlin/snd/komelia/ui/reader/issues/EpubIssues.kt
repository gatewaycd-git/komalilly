// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_number_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_slider
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_page_retry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.getString
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.Theme
import snd.komelia.ui.reader.epub.hex
import snd.komga.client.book.KomgaBookId
import snd.webview.KomeliaWebview
import kotlin.io.encoding.Base64

/**
 * fork (25 Dec, 1.1): the strip of covers in the readers for EPUB books. They are web pages with a bar of their own, so
 * the strip is drawn there (komelia-epub-reader/issue-strip); this answers what it asks for.
 */
internal class EpubIssues(
    private val issueList: IssueList,
    private val bookApi: KomgaBookApi,
    private val book: StateFlow<KomeliaBook?>,
    private val theme: () -> Theme?,
    private val onOpen: (KomeliaBook) -> Unit,
) {
    suspend fun bind(webview: KomeliaWebview) {
        webview.bind<Unit, EpubStrip?>("issueStrip") { strip() }
        webview.bind<KomgaBookId, String?>("issueCover") { cover(it) }
        webview.bind<KomgaBookId, Unit>("issueOpen") { open(it) }
    }

    internal suspend fun strip(): EpubStrip? {
        val current = book.value ?: return null
        issueList.openAndWait(current)
        val issues = issueList.issues.value
        val isMixed = issues.distinctBy { it.seriesId }.size > 1
        return EpubStrip(
            current = current.id.value,
            // the reader goes on to other books by itself, and may be past the list
            issues = if (issues.any { it.id == current.id }) issues.map { forStrip(it, current.id, isMixed) }
            else emptyList(),
            isFailed = issueList.failed.value,
            words = StripWords(
                slider = getString(Res.string.issue_strip_slider),
                failed = getString(Res.string.issue_strip_failed),
                retry = getString(Res.string.reader_page_retry),
            ),
            colors = theme()?.colorScheme?.let {
                // tertiary: the accent of places and marks on the covers everywhere in the app
                StripColors(accent = it.tertiary.hex(), primary = it.primary.hex(), onPrimary = it.onPrimary.hex())
            },
        )
    }

    private suspend fun forStrip(issue: KomeliaBook, current: KomgaBookId, isMixed: Boolean): EpubStripIssue {
        val place = placeIn(issue, current)
        val state = textFor(place)
        val number = issue.metadata.number
        return EpubStripIssue(
            id = issue.id.value,
            number = if (isMixed) getString(Res.string.issue_strip_number_in, number, issue.seriesTitle)
            else getString(Res.string.issue_strip_number, number),
            state = getString(state.text, *state.args),
            open = getString(Res.string.issue_strip_open, number),
            part = partRead(issue),
            isRead = place == IssuePlace.Read,
            isDownloaded = issue.downloaded,
        )
    }

    /** As an address the page can show by itself: a browser looks at the picture for what kind it is. */
    internal suspend fun cover(id: KomgaBookId): String? =
        bookApi.getDefaultThumbnail(id)?.let { "data:image/jpeg;base64,${Base64.encode(it)}" }

    internal fun open(id: KomgaBookId) {
        val issue = issueList.issues.value.firstOrNull { it.id == id }
        if (issue != null && id != book.value?.id) onOpen(issue)
    }
}

/** StripContent in issue-strip.ts. */
@Serializable
internal class EpubStrip(
    val current: String,
    val issues: List<EpubStripIssue>,
    val isFailed: Boolean,
    val words: StripWords,
    val colors: StripColors?,
)

@Serializable
internal class EpubStripIssue(
    val id: String,
    val number: String,
    val state: String,
    val open: String,
    val part: Float,
    val isRead: Boolean,
    val isDownloaded: Boolean,
)

@Serializable
internal class StripWords(val slider: String, val failed: String, val retry: String)

@Serializable
internal class StripColors(val accent: String, val primary: String, val onPrimary: String)
