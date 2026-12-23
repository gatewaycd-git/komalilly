// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.LayoutDirection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_end
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_next_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_next_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_next_panel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_previous_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_previous_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_previous_panel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_scroll_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_scroll_down
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_scroll_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_turn_scroll_up
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.ContinuousReadingDirection
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.continuous.ContinuousReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderState

/** What going back and going on is called: it depends on how the book is read. */
internal enum class TurnWords(val back: StringResource, val on: StringResource) {
    PAGES(Res.string.reader_turn_previous_page, Res.string.reader_turn_next_page),
    PANELS(Res.string.reader_turn_previous_panel, Res.string.reader_turn_next_panel),
    DOWN_THE_PAGE(Res.string.reader_turn_scroll_up, Res.string.reader_turn_scroll_down),
    ALONG_THE_PAGES(Res.string.reader_turn_scroll_back, Res.string.reader_turn_scroll_on),
}

/** Where a reader is in the book, as far as the next step goes. */
internal enum class TurnPlace { BEFORE_THE_BOOK, FIRST, BETWEEN, LAST, FIRST_AND_LAST, AFTER_THE_BOOK }

internal fun turnPlace(
    isFirst: Boolean,
    isLast: Boolean,
    isBeforeTheBook: Boolean,
    isAfterTheBook: Boolean,
): TurnPlace = when {
    isBeforeTheBook -> TurnPlace.BEFORE_THE_BOOK
    isAfterTheBook -> TurnPlace.AFTER_THE_BOOK
    isFirst && isLast -> TurnPlace.FIRST_AND_LAST
    isFirst -> TurnPlace.FIRST
    isLast -> TurnPlace.LAST
    else -> TurnPlace.BETWEEN
}

/** What the step back does at [place]; null: there is nothing to go to. */
internal fun backFrom(place: TurnPlace, words: TurnWords, hasPreviousBook: Boolean): StringResource? = when (place) {
    TurnPlace.BEFORE_THE_BOOK, TurnPlace.FIRST, TurnPlace.FIRST_AND_LAST ->
        Res.string.reader_turn_previous_book.takeIf { hasPreviousBook }

    TurnPlace.BETWEEN, TurnPlace.LAST, TurnPlace.AFTER_THE_BOOK -> words.back
}

/** What the step on does at [place]; null: there is nothing to go to. */
internal fun onFrom(place: TurnPlace, words: TurnWords, hasNextBook: Boolean): StringResource? = when (place) {
    TurnPlace.BEFORE_THE_BOOK, TurnPlace.FIRST, TurnPlace.BETWEEN -> words.on
    TurnPlace.LAST, TurnPlace.FIRST_AND_LAST ->
        if (hasNextBook) Res.string.reader_turn_next_book else Res.string.reader_turn_end

    TurnPlace.AFTER_THE_BOOK -> Res.string.reader_turn_next_book.takeIf { hasNextBook }
}

/** How the book is read now: what turning is called, and which way it goes. */
internal class ReadingWay(val words: TurnWords, val direction: LayoutDirection)

@Composable
internal fun readingWay(
    readerType: ReaderType,
    paged: PagedReaderState,
    continuous: ContinuousReaderState,
    panels: PanelsReaderState?,
): ReadingWay = when (readerType) {
    ReaderType.PAGED -> ReadingWay(TurnWords.PAGES, directionOf(paged.readingDirection.collectAsState().value))
    ReaderType.PANELS -> ReadingWay(
        TurnWords.PANELS,
        directionOf(panels?.readingDirection?.collectAsState()?.value ?: PagedReadingDirection.LEFT_TO_RIGHT)
    )

    ReaderType.CONTINUOUS -> when (continuous.readingDirection.collectAsState().value) {
        ContinuousReadingDirection.TOP_TO_BOTTOM -> ReadingWay(TurnWords.DOWN_THE_PAGE, LayoutDirection.Ltr)
        ContinuousReadingDirection.LEFT_TO_RIGHT -> ReadingWay(TurnWords.ALONG_THE_PAGES, LayoutDirection.Ltr)
        ContinuousReadingDirection.RIGHT_TO_LEFT -> ReadingWay(TurnWords.ALONG_THE_PAGES, LayoutDirection.Rtl)
    }
}

private fun directionOf(direction: PagedReadingDirection) = when (direction) {
    PagedReadingDirection.LEFT_TO_RIGHT -> LayoutDirection.Ltr
    PagedReadingDirection.RIGHT_TO_LEFT -> LayoutDirection.Rtl
}

@Composable
internal fun pagedTurnSteps(reader: ReaderState, paged: PagedReaderState): PageTurnSteps {
    val spreads = paged.pageSpreads.collectAsState().value
    val index = paged.currentSpreadIndex.collectAsState().value
    val card = paged.transitionPage.collectAsState().value
    val place = turnPlace(
        isFirst = index <= 0,
        isLast = index >= spreads.lastIndex,
        isBeforeTheBook = card is PagedReaderState.TransitionPage.BookStart,
        isAfterTheBook = card is PagedReaderState.TransitionPage.BookEnd,
    )
    val direction = directionOf(paged.readingDirection.collectAsState().value)
    return stepsAt(place, TurnWords.PAGES, reader, placeLabel(spreads, index, direction).takeIf { card == null })
}

@Composable
internal fun panelTurnSteps(reader: ReaderState, panels: PanelsReaderState): PageTurnSteps {
    val pages = panels.pageMetadata.collectAsState().value
    val index = panels.currentPageIndex.collectAsState().value
    val card = panels.transitionPage.collectAsState().value
    val onPage = panels.currentPage.collectAsState().value?.panelData
    // after a page's last panel the whole page is shown once more, unless that panel is nearly all of it
    val isPageDone = onPage == null || onPage.panels.isEmpty() || index.panel >= onPage.panels.lastIndex &&
        (onPage.panelCoversMajorityOfImage || index.isLastPanelZoomOutActive)
    val place = turnPlace(
        isFirst = index.page <= 0 && index.panel <= 0,
        isLast = index.page >= pages.lastIndex && isPageDone,
        isBeforeTheBook = card is PagedReaderState.TransitionPage.BookStart,
        isAfterTheBook = card is PagedReaderState.TransitionPage.BookEnd,
    )
    val direction = directionOf(panels.readingDirection.collectAsState().value)
    val label = placeLabel(pages.map { listOf(it) }, index.page, direction)
    return stepsAt(place, TurnWords.PANELS, reader, label.takeIf { card == null })
}

@Composable
internal fun continuousTurnSteps(continuous: ContinuousReaderState, words: TurnWords): PageTurnSteps {
    val pages = continuous.currentBookPages.collectAsState(emptyList()).value
    val index = continuous.currentBookPageIndex.collectAsState(0).value
    // the books follow each other in one long row: there is always something to scroll to but at its very ends
    return PageTurnSteps(
        back = stringResource(words.back),
        on = stringResource(words.on),
        place = placeLabel(pages.map { listOf(it) }, index, LayoutDirection.Ltr),
    )
}

@Composable
private fun stepsAt(place: TurnPlace, words: TurnWords, reader: ReaderState, label: String?): PageTurnSteps {
    val books = reader.booksState.collectAsState().value
    return PageTurnSteps(
        back = backFrom(place, words, hasPreviousBook = books?.previousBook != null)?.let { stringResource(it) },
        on = onFrom(place, words, hasNextBook = books?.nextBook != null)?.let { stringResource(it) },
        place = label,
    )
}

/** "12 / 28", or "12-13 / 28" for two pages side by side: where you are and how much there is. Null: no pages. */
internal fun placeLabel(pageSpreads: List<List<PageMetadata>>, index: Int, direction: LayoutDirection): String? {
    if (pageSpreads.isEmpty()) return null
    val pages = pageSpreads.getOrElse(index) { pageSpreads.last() }.map { it.pageNumber }
    val shown = if (direction == LayoutDirection.Rtl) pages.reversed() else pages
    return shown.joinToString("-") + " / " + (pageSpreads.last().maxOfOrNull { it.pageNumber } ?: 0)
}
