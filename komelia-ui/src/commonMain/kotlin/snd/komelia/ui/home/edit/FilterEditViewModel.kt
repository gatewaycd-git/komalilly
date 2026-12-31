// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home.edit

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilterRepository
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.home.BookFilterData
import snd.komelia.ui.home.HomeFilterData
import snd.komelia.ui.home.SeriesFilterData
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibrary

private val logger = KotlinLogging.logger("snd.komelia.ui.home.edit.FilterEditViewModel")

class FilterEditViewModel(
    private val initialFilters: List<HomeFilterData>?,
    private val appNotifications: AppNotifications,
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
    private val readListApi: KomgaReadListApi,
    private val collectionApi: KomgaCollectionsApi,
    private val referentialApi: KomgaReferentialApi,
    private val filterRepository: HomeScreenFilterRepository,
    private val libraries: Flow<List<KomgaLibrary>>,
    cardWidthFlow: Flow<Dp>,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {
    private val filterSuggestionOptions = MutableStateFlow(
        FilterSuggestionOptions(
            tags = emptyList(),
            genres = emptyList(),
            authors = emptyList(),
            publishers = emptyList(),
            languages = emptyList(),
            libraries = emptyList(),
            sharingLabels = emptyList()
        )
    )

    val cardWidth = cardWidthFlow.stateIn(screenModelScope, Eagerly, DEFAULT_CARD_WIDTH.dp)
    val filters = MutableStateFlow<List<FilterEditState>>(emptyList())

    /**
     * fork (24 Dec): every row, as stored, those turned off too; [initialFilters] only gives what Home has loaded of
     * them. Editing began with the rows on screen, and leaving it saved those as all there are: the ones turned off
     * were deleted, and every row when Home hadn't loaded.
     */
    private suspend fun loadRows() {
        if (state.value !is Uninitialized) return
        try {
            filters.value = filterRepository.getFilters().first().map { editState(it) }
            mutableState.value = LoadState.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.catching(e)
            mutableState.value = LoadState.Error(e)
        }
    }

    private fun editState(row: HomeScreenFilter?, type: FilterType = FilterType.Book): FilterEditState {
        val loaded = initialFilters?.firstOrNull { it.filter == row && !it.failed }
        return when {
            row is SeriesHomeScreenFilter || (row == null && type == FilterType.Series) -> SeriesFilterEditState(
                seriesApi = seriesApi,
                collectionApi = collectionApi,
                appNotifications = appNotifications,
                coroutineScope = screenModelScope,
                options = filterSuggestionOptions,
                cardWidth = cardWidth,
                initialFilter = row as SeriesHomeScreenFilter?,
                initialSeries = (loaded as? SeriesFilterData)?.series,
            )

            else -> BookFilterEditState(
                seriesApi = seriesApi,
                bookApi = bookApi,
                readListApi = readListApi,
                appNotifications = appNotifications,
                coroutineScope = screenModelScope,
                options = filterSuggestionOptions,
                cardWidth = cardWidth,
                initialFilter = row as BooksHomeScreenFilter?,
                initialBooks = (loaded as? BookFilterData)?.books,
            )
        }
    }

    suspend fun initialize() {
        loadRows()
        appNotifications.runCatchingToNotifications {
            val tags = referentialApi.getBookTags()
            val genres = referentialApi.getGenres()
            val authors = referentialApi.getAuthors(pageRequest = KomgaPageRequest(unpaged = true)).content
            val sharingLabels = referentialApi.getSharingLabels()
            val languages = referentialApi.getLanguages()
            val publishers = referentialApi.getPublishers()
            filterSuggestionOptions.value = FilterSuggestionOptions(
                tags = tags,
                genres = genres,
                libraries = libraries.first(),
                authors = authors,
                sharingLabels = sharingLabels,
                languages = languages,
                publishers = publishers
            )
        }
    }

    fun onFilterReorder(from: Int, to: Int) {
        filters.update { current ->
            val updated = current.toMutableList()
            val moved = updated.removeAt(from)
            updated.add(to, moved)
            updated
        }
    }

    fun onFilterAdd(type: FilterType) {
        filters.update { current -> current.plus(editState(null, type)) }
    }

    fun onFilterRemove(filter: FilterEditState) {
        filters.update { current -> current.minus(filter) }

    }

    fun onResetFiltersToDefault() {
        screenModelScope.launch {
            val defaultFilters = getDefaultFilters()
            filters.value = defaultFilters.map { editState(it) }
            filterRepository.putFilters(defaultFilters)
        }
    }

    /** Whether the rows are saved, and the editor may close; if not, the user is told, and the changes stay here. */
    suspend fun onEditEnd(): Boolean {
        if (state.value !is LoadState.Success) return true // fork: the rows weren't read: nothing to save
        return appNotifications.runCatchingToNotifications {
            filters.value.forEach { it.naming?.join() }
            filterRepository.putFilters(filters.value.mapIndexed { index, row -> row.toFilter(index + 1) })
        }.isSuccess
    }

    enum class FilterType {
        Series, Book
    }
}