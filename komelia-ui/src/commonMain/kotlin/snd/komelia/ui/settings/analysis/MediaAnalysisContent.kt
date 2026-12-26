// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.analysis

import snd.komelia.ui.strings.text
import snd.komelia.ui.LocalTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_media_analysis_nothing_to_show
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_media_analysis_nothing_to_show_desc
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubPanel
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.strings.AppStrings

@Composable
fun MediaAnalysisContent(
    books: List<KomeliaBook>,
    onBookClick: (KomeliaBook) -> Unit,
    currentPage: Int,
    totalPages: Int,
    onPageChange: (Int) -> Unit
) {
    // fork: a card group with a row per book; page buttons only when there is more than one page
    if (totalPages > 1) Pagination(
        totalPages = totalPages,
        currentPage = currentPage,
        onPageChange = onPageChange,
        modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
    )
    HubGroup {
        if (books.isEmpty()) {
            HubPanel {
                Text(stringResource(Res.string.settings_media_analysis_nothing_to_show))
                Text(
                    stringResource(Res.string.settings_media_analysis_nothing_to_show_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            books.forEachIndexed { index, book ->
                if (index > 0) RowDivider()
                BookAnalysisRow(book = book, onBookClick = onBookClick)
            }
        }
    }
    if (totalPages > 1) Pagination(
        totalPages = totalPages,
        currentPage = currentPage,
        onPageChange = onPageChange,
        modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
    )
}

@Composable
private fun BookAnalysisRow(
    book: KomeliaBook,
    onBookClick: (KomeliaBook) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            book.name,
            style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.Underline),
            modifier = Modifier.clickable { onBookClick(book) }.cursorForHand()
        )
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val status = stringResource(book.media.status.text)
                Text(
                    "$status: ${AppStrings.getMessageStringForCode(book.media.comment)}",
                    color = LocalTheme.current.colors.warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    book.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${book.media.mediaType} · ${book.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
