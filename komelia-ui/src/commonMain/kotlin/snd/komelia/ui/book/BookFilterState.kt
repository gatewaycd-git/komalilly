// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.book

import snd.komelia.ui.series.SeriesFilterState.Format
import snd.komga.client.search.KomgaSearchOperator
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.book.BooksFilterState.BooksSort
import snd.komelia.ui.book.BookFilter.Companion.DEFAULT
import snd.komelia.ui.series.SeriesFilterState.TagExclusionMode
import snd.komelia.ui.series.SeriesFilterState.TagInclusionMode
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.KomgaSearchCondition
data class BookFilter(
    /** Browse > Books' search box (series pages don't search). */
    val searchTerm: String = "",
    val sortOrder: BooksSort = BooksSort.NUMBER_ASC,
    val readStatus: List<KomgaReadStatus> = emptyList(),
    val includeTags: List<String> = emptyList(),
    val excludeTags: List<String> = emptyList(),
    val inclusionMode: TagInclusionMode = TagInclusionMode.INCLUDE_IF_ALL_MATCH,
    val exclusionMode: TagExclusionMode = TagExclusionMode.EXCLUDE_IF_ANY_MATCH,
    val authors: List<KomgaAuthor> = emptyList(),
    /** Browse > Books: release years (any of them). */
    val releaseDates: List<String> = emptyList(),
    /** Browse > Books: one-shots only, or no one-shots. */
    val oneshot: Format = Format.ANY,
    /** fork: only these libraries (a server's, a folder's, this device's), named [librariesName] on the chip */
    val libraries: List<KomgaLibraryId> = emptyList(),
    val librariesName: String = "",
) {
    companion object {
        val DEFAULT = BookFilter()
    }

    fun addConditionTo(builder: BookConditionBuilder) {
        if (libraries.isNotEmpty()) {
            builder.anyOf { libraries.forEach { library { isEqualTo(it) } } }
        }

        if (readStatus.isNotEmpty()) {
            builder.anyOf {
                readStatus.forEach { readStatus { isEqualTo(it) } }
            }
        }

        if (includeTags.isNotEmpty()) {
            when (inclusionMode) {
                TagInclusionMode.INCLUDE_IF_ALL_MATCH -> builder.allOf {
                    includeTags.forEach { tag { isEqualTo(it) } }
                }

                TagInclusionMode.INCLUDE_IF_ANY_MATCH -> builder.anyOf {
                    includeTags.forEach { tag { isEqualTo(it) } }
                }
            }
        }
        if (excludeTags.isNotEmpty()) {
            when (exclusionMode) {
                TagExclusionMode.EXCLUDE_IF_ANY_MATCH -> builder.allOf {
                    excludeTags.forEach { tag { isNotEqualTo(it) } }
                }

                TagExclusionMode.EXCLUDE_IF_ALL_MATCH -> builder.anyOf {
                    excludeTags.forEach { tag { isNotEqualTo(it) } }
                }
            }
        }

        authors.forEach {
            builder.author { isEqualTo(KomgaSearchCondition.AuthorMatch(it.name, null)) }
        }
        addReleaseYearsTo(builder)
    }

    private fun addReleaseYearsTo(builder: BookConditionBuilder) {
        if (releaseDates.isEmpty()) return
        builder.anyOf {
            releaseDates.mapNotNull { it.toIntOrNull() }.forEach { year ->
                allOf {
                    releaseDate { isAfter(LocalDate(year - 1, 12, 31).atStartOfDayIn(TimeZone.UTC)) }
                    releaseDate { isBefore(LocalDate(year + 1, 1, 1).atStartOfDayIn(TimeZone.UTC)) }
                }
            }
        }
    }

    /**
     * Conditions the client's book builder has no method for (one-shots); combine them with the built condition
     * through [withExtraConditions].
     */
    private fun extraConditions(): List<KomgaSearchCondition.BookCondition> = when (oneshot) {
        Format.ANY -> emptyList()
        Format.ONESHOT -> listOf(KomgaSearchCondition.OneShot(KomgaSearchOperator.IsTrue))
        Format.NOT_ONESHOT -> listOf(KomgaSearchCondition.OneShot(KomgaSearchOperator.IsFalse))
    }

    fun withExtraConditions(condition: KomgaSearchCondition.BookCondition): KomgaSearchCondition.BookCondition {
        val extra = extraConditions()
        return if (extra.isEmpty()) condition else KomgaSearchCondition.AllOfBook(listOf(condition) + extra)
    }
}

class BooksFilterState(
    private val series: StateFlow<KomeliaSeries?>,
    private val referentialApi: KomgaReferentialApi,
    private val appNotifications: AppNotifications,
    /** Non-null: filters the books of this library (null value = all libraries) instead of a series. */
    private val library: StateFlow<KomgaLibrary?>? = null,
) {

    private val mutableFilterState = MutableStateFlow(BookFilter())
    val state = mutableFilterState.asStateFlow()

    var isChanged by mutableStateOf(false)
        private set
    var tagOptions by mutableStateOf<List<String>>(emptyList())
        private set
    var authorsOptions by mutableStateOf<List<KomgaAuthor>>(emptyList())
        private set

    /** Browse > Books only: the release years and one-shot filters (on a series page they mean little). */
    val isBrowse: Boolean get() = library != null

    /** Release years to offer; Komga has no book release-year lookup, so the library's series years. */
    var releaseDateOptions by mutableStateOf<List<String>>(emptyList())
        private set

    suspend fun initialize() {

        appNotifications.runCatchingToNotifications {
            if (library != null) {
                val libraryIds = listOfNotNull(library.value?.id)
                tagOptions = referentialApi.getBookTags(libraryIds = libraryIds)
                releaseDateOptions = referentialApi.getSeriesReleaseDates(libraryIds = libraryIds)
                authorsOptions = referentialApi
                    .getAuthors(libraryIds = libraryIds, pageRequest = KomgaPageRequest(unpaged = true)).content
                    .distinctBy { it.name }
                return@runCatchingToNotifications
            }
            val series = series.filterNotNull().first()
            tagOptions = referentialApi.getBookTags(seriesId = series.id)
            authorsOptions = referentialApi
                .getAuthors(seriesId = series.id, pageRequest = KomgaPageRequest(unpaged = true)).content
                .distinctBy { it.name }
        }
    }

    fun onSearchTermChange(searchTerm: String) {
        if (state.value.searchTerm == searchTerm) return
        mutableFilterState.update { it.copy(searchTerm = searchTerm) }
        checkIfAllDefault()
    }

    /** Browse's filter chips: change the filter directly (e.g. drop one value). */
    fun update(transform: (BookFilter) -> BookFilter) {
        mutableFilterState.update(transform)
        checkIfAllDefault()
    }

    /** Browse's Reset / Clear all: every filter back to "any", keeping the search and the sort. */
    fun clearFilters() = update { DEFAULT.copy(searchTerm = it.searchTerm, sortOrder = it.sortOrder) }

    fun onReleaseDateSelect(releaseDate: String) {
        mutableFilterState.update { current ->
            current.copy(
                releaseDates = if (releaseDate in current.releaseDates) current.releaseDates - releaseDate
                else current.releaseDates + releaseDate
            )
        }
        checkIfAllDefault()
    }

    fun onFormatToggle() {
        mutableFilterState.update {
            it.copy(
                oneshot = when (it.oneshot) {
                    Format.ANY -> Format.ONESHOT
                    Format.ONESHOT -> Format.NOT_ONESHOT
                    Format.NOT_ONESHOT -> Format.ANY
                }
            )
        }
        checkIfAllDefault()
    }

    fun onSortOrderChange(sortOrder: BooksSort) {
        mutableFilterState.update { current ->
            current.copy(sortOrder = sortOrder)
        }
        checkIfAllDefault()
    }

    fun onReadStatusSelect(readStatus: KomgaReadStatus) {
        mutableFilterState.update { current ->
            current.copy(
                readStatus = if (current.readStatus.contains(readStatus)) {
                    current.readStatus.minus(readStatus)
                } else {
                    current.readStatus.plus(readStatus)
                }
            )

        }
        checkIfAllDefault()
    }

    fun onAuthorSelect(author: KomgaAuthor) {
        mutableFilterState.update { current ->
            val authorsByName = authorsOptions.filter { it.name == author.name }
            current.copy(
                authors =
                    if (current.authors.contains(author)) current.authors.filter { it.name != author.name }
                    else current.authors.plus(authorsByName)
            )
        }

        checkIfAllDefault()
    }

    fun onTagSelect(tag: String) {
        mutableFilterState.update { current ->
            if (current.includeTags.contains(tag)) {
                current.copy(
                    includeTags = current.includeTags.minus(tag),
                    excludeTags = current.excludeTags.plus(tag)
                )
            } else if (current.excludeTags.contains(tag)) {
                current.copy(
                    excludeTags = current.excludeTags.minus(tag)
                )
            } else current.copy(
                includeTags = current.includeTags.plus(tag)
            )
        }
        checkIfAllDefault()
    }

    fun onInclusionModeChange(mode: TagInclusionMode) {
        mutableFilterState.update { current -> current.copy(inclusionMode = mode) }
        checkIfAllDefault()
    }

    fun onExclusionModeChange(mode: TagExclusionMode) {
        mutableFilterState.update { current -> current.copy(exclusionMode = mode) }
        checkIfAllDefault()
    }

    fun resetTagFilters() {
        mutableFilterState.update {
            it.copy(
                includeTags = DEFAULT.includeTags,
                excludeTags = DEFAULT.excludeTags,
                inclusionMode = DEFAULT.inclusionMode,
                exclusionMode = DEFAULT.exclusionMode
            )
        }
        checkIfAllDefault()
    }

    private fun checkIfAllDefault() {
        isChanged = state.value != DEFAULT
    }

    /** [groupsBySeries]: across series (Browse > Books) this order keeps each series' books together. */
    enum class BooksSort(val komgaSort: KomgaBooksSort, val groupsBySeries: Boolean = false) {
        NUMBER_ASC(KomgaBooksSort.byNumberAsc(), groupsBySeries = true),
        NUMBER_DESC(KomgaBooksSort.byNumberDesc(), groupsBySeries = true),
        // fork: the same kinds of order as series offer
        TITLE_ASC(KomgaBooksSort.byTitleAsc()),
        TITLE_DESC(KomgaBooksSort.byTitleDesc()),
        DATE_ADDED_DESC(KomgaBooksSort.byCreatedDateDesc()),
        DATE_ADDED_ASC(KomgaBooksSort.byCreatedDateAsc()),
        RELEASE_DATE_DESC(KomgaBooksSort.byReleaseDateDesc()),
        RELEASE_DATE_ASC(KomgaBooksSort.byReleaseDateAsc()),
        READ_DATE_DESC(KomgaBooksSort.byReadDateDesc()),
//        FILENAME_ASC(KomgaBooksSort.byFileNameAsc()),
//        FILENAME_DESC(KomgaBooksSort.byFileNameDesc()),
//        RELEASE_DATE_ASC(KomgaBooksSort.byReleaseDateAsc()),
//        RELEASE_DATE_DESC(KomgaBooksSort.byReleaseDateDesc()),
        ;

        companion object {
            /**
             * fork: Browse > Books' orders while the A-Z strip is on: number (series by name, each in order) and title;
             * date orders are on Home's shelves. Series pages keep every order.
             */
            val STRIP = listOf(NUMBER_ASC, NUMBER_DESC, TITLE_ASC, TITLE_DESC)
        }
    }
}
