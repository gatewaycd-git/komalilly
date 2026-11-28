// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_alternative_titles
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_release_year
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_summary_from_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_unavailable
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.ExpandableText
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.strings.AppStrings
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.series.KomgaAlternativeTitle
import snd.komga.client.series.KomgaSeriesStatus
import snd.komga.client.series.KomgaSeriesStatus.ABANDONED
import snd.komga.client.series.KomgaSeriesStatus.ENDED
import snd.komga.client.series.KomgaSeriesStatus.HIATUS
import snd.komga.client.series.KomgaSeriesStatus.ONGOING
import snd.komelia.ui.common.looks.LibrarySourcePills
import snd.komelia.ui.common.looks.librarySource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_from

@Composable
fun SeriesSummary(
    seriesSummary: String,
    bookSummary: String,
    bookSummaryNumber: String,
    /** fork: lines shown folded, with a small "More…" (phones: a few; wide screens: down to the cover's end) */
    foldedLines: Int = 9,
) {
    val bookSummaryString = stringResource(Res.string.series_summary_from_book, bookSummaryNumber, bookSummary)
    val summaryText = remember(seriesSummary, bookSummary) {
        if (seriesSummary.isNotBlank()) seriesSummary
        else if (bookSummary.isNotBlank()) bookSummaryString
        else null
    }
    if (summaryText != null) {
        // fork: room to breathe: taller lines and space above and below
        ExpandableText(
            text = summaryText,
            style = summaryStyle(),
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            foldedLines = foldedLines,
            smallToggle = true,
        )
    }
}

/** fork: the description's text on series and book pages: body text with taller lines. */
@Composable
fun summaryStyle() = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp)
