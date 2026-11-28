// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.LocalAlphabetStrip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_age
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_complete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_incomplete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_not
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_not_oneshot
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_chip_oneshot
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.book.BooksFilterState
import snd.komelia.ui.series.SeriesFilterState
import snd.komelia.ui.series.SeriesFilterState.Completion
import snd.komelia.ui.series.SeriesFilterState.Format
import snd.komelia.ui.strings.AppStrings

/** Every value applied in the Series filters, each removable on its own. Search and sort are not filters here. */
@Composable
fun seriesAppliedFilters(
    state: SeriesFilterState,
    /** fork: removing the libraries chip clears it for the whole Browse page (every tab) */
    onClearLibraries: (() -> Unit)? = null,
): List<AppliedFilter> {
    val f = state.state.collectAsState().value
    val not: @Composable (String) -> String = { stringResource(Res.string.browse_chip_not, it) }
    return buildList {
        // fork: a server's, a folder's or this device's libraries, from a pill on a series or book page
        if (f.libraries.isNotEmpty()) {
            add(AppliedFilter(f.librariesName) {
                onClearLibraries?.invoke() ?: state.update { it.copy(libraries = emptyList(), librariesName = "") }
            })
        }
        f.readStatus.forEach { v ->
            add(AppliedFilter(stringResource(AppStrings.forSeriesReadStatus(v))) {
                state.update { it.copy(readStatus = it.readStatus - v) }
            })
        }
        f.publicationStatus.forEach { v ->
            add(AppliedFilter(stringResource(AppStrings.forPublicationStatus(v))) {
                state.update { it.copy(publicationStatus = it.publicationStatus - v) }
            })
        }
        f.includeGenres.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(includeGenres = it.includeGenres - v) } })
        }
        f.includeTags.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(includeTags = it.includeTags - v) } })
        }
        f.excludeGenres.forEach { v ->
            add(AppliedFilter(not(v)) { state.update { it.copy(excludeGenres = it.excludeGenres - v) } })
        }
        f.excludeTags.forEach { v ->
            add(AppliedFilter(not(v)) { state.update { it.copy(excludeTags = it.excludeTags - v) } })
        }
        f.authors.distinctBy { it.name }.forEach { a ->
            add(AppliedFilter(a.name) {
                state.update { it.copy(authors = it.authors.filter { x -> x.name != a.name }) }
            })
        }
        f.publishers.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(publishers = it.publishers - v) } })
        }
        f.languages.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(languages = it.languages - v) } })
        }
        f.releaseDates.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(releaseDates = it.releaseDates - v) } })
        }
        f.ageRatings.forEach { v ->
            add(AppliedFilter(stringResource(Res.string.browse_chip_age, v)) {
                state.update { it.copy(ageRatings = it.ageRatings - v) }
            })
        }
        when (f.complete) {
            Completion.ANY -> {}
            Completion.COMPLETE -> add(AppliedFilter(stringResource(Res.string.browse_chip_complete)) {
                state.update { it.copy(complete = Completion.ANY) }
            })
            Completion.INCOMPLETE -> add(AppliedFilter(stringResource(Res.string.browse_chip_incomplete)) {
                state.update { it.copy(complete = Completion.ANY) }
            })
        }
        when (f.oneshot) {
            Format.ANY -> {}
            Format.ONESHOT -> add(AppliedFilter(stringResource(Res.string.browse_chip_oneshot)) {
                state.update { it.copy(oneshot = Format.ANY) }
            })
            Format.NOT_ONESHOT -> add(AppliedFilter(stringResource(Res.string.browse_chip_not_oneshot)) {
                state.update { it.copy(oneshot = Format.ANY) }
            })
        }
    }
}

/** Every value applied in the Books filters, each removable on its own. */
@Composable
fun booksAppliedFilters(
    state: BooksFilterState,
    /** fork: removing the libraries chip clears it for the whole Browse page (every tab) */
    onClearLibraries: (() -> Unit)? = null,
): List<AppliedFilter> {
    val f = state.state.collectAsState().value
    return buildList {
        // fork: a server's, a folder's or this device's libraries, from a pill on a series or book page
        if (f.libraries.isNotEmpty()) {
            add(AppliedFilter(f.librariesName) {
                onClearLibraries?.invoke() ?: state.update { it.copy(libraries = emptyList(), librariesName = "") }
            })
        }
        f.readStatus.forEach { v ->
            add(AppliedFilter(stringResource(AppStrings.forReadStatus(v))) {
                state.update { it.copy(readStatus = it.readStatus - v) }
            })
        }
        f.authors.distinctBy { it.name }.forEach { a ->
            add(AppliedFilter(a.name) {
                state.update { it.copy(authors = it.authors.filter { x -> x.name != a.name }) }
            })
        }
        f.includeTags.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(includeTags = it.includeTags - v) } })
        }
        f.excludeTags.forEach { v ->
            add(AppliedFilter(stringResource(Res.string.browse_chip_not, v)) {
                state.update { it.copy(excludeTags = it.excludeTags - v) }
            })
        }
        f.releaseDates.forEach { v ->
            add(AppliedFilter(v) { state.update { it.copy(releaseDates = it.releaseDates - v) } })
        }
        when (f.oneshot) {
            Format.ANY -> {}
            Format.ONESHOT -> add(AppliedFilter(stringResource(Res.string.browse_chip_oneshot)) {
                state.update { it.copy(oneshot = Format.ANY) }
            })
            Format.NOT_ONESHOT -> add(AppliedFilter(stringResource(Res.string.browse_chip_not_oneshot)) {
                state.update { it.copy(oneshot = Format.ANY) }
            })
        }
    }
}

/** Browse's series orders: title only while the A-Z strip is on. */
@Composable
fun browseSeriesSorts(): List<LibrarySeriesTabState.SeriesSort> =
    if (LocalAlphabetStrip.current) LibrarySeriesTabState.SeriesSort.STRIP else LibrarySeriesTabState.SeriesSort.entries

/** Browse > Books' orders: number and title only while the A-Z strip is on. */
@Composable
fun browseBookSorts(): List<BooksFilterState.BooksSort> =
    if (LocalAlphabetStrip.current) BooksFilterState.BooksSort.STRIP else BooksFilterState.BooksSort.entries

/** The Sort chip's choices for series. */
@Composable
fun seriesSortChoices(state: SeriesFilterState): List<SortChoice> {
    val current = state.state.collectAsState().value.sortOrder
    return browseSeriesSorts().map { sort ->
        SortChoice(stringResource(AppStrings.forSeriesSort(sort)), sort == current) { state.onSortOrderChange(sort) }
    }
}

/** The Sort chip's choices for books. */
@Composable
fun booksSortChoices(state: BooksFilterState): List<SortChoice> {
    val current = state.state.collectAsState().value.sortOrder
    return browseBookSorts().map { sort ->
        SortChoice(stringResource(AppStrings.forBookSort(sort)), sort == current) { state.onSortOrderChange(sort) }
    }
}
