// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.ui.reader.image.ReaderState

private val GROWN_COVER = 112.dp
private val GROWN_COVER_WIDE = 124.dp

/** The title above and the page slider below, which the grown strip leaves free. */
private val OTHER_CONTROLS = 120.dp
private val OTHER_CONTROLS_WIDE = 70.dp

/** The strip of covers in the reader for books of pictures. [isWide]: above the page, with the controls beside it. */
@Composable
internal fun ReaderIssues(
    reader: ReaderState,
    state: IssueStripState,
    isRightToLeft: Boolean,
    isWide: Boolean,
    areaHeight: Dp,
    modifier: Modifier,
) {
    val current = reader.booksState.collectAsState().value?.currentBook ?: return
    val issues = reader.issueList.issues.collectAsState().value
    val isFailed = reader.issueList.failed.collectAsState().value
    Column(if (isWide) modifier.windowInsetsPadding(WindowInsets.statusBars) else modifier) {
        if (issues.any { it.id == current.id }) IssueStrip(
            content = IssueStripContent(issues, current.id, reader::turnedTo),
            state = state,
            isRightToLeft = isRightToLeft,
            onOpen = reader::jumpTo,
            grownCover = if (isWide) GROWN_COVER_WIDE else GROWN_COVER,
            roomFor = areaHeight - if (isWide) OTHER_CONTROLS_WIDE else OTHER_CONTROLS,
        )
        if (isFailed) IssueStripFailed(onRetry = reader::onControlsShown)
    }
}
