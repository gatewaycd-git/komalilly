// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.KomgaSearchOperator
import snd.komga.client.search.SeriesConditionBuilder
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.book.KomgaBookSearch

/**
 * Leaves the Komga libraries switched off in Settings > Accounts & libraries ([hidden]) out of every list that
 * spans libraries: "All libraries" on Home, Browse and Search get "not in library X" for each hidden one, and On deck
 * and the new / updated series shelves get the [shown] libraries instead of "all". A list that names a library,
 * series, collection or read list is left alone, so a series reached from somewhere else still shows its books.
 * Nothing changes while no library is hidden.
 */
class HiddenLibrariesKomgaApi(
    private val inner: KomgaApi,
    private val hidden: () -> Set<KomgaLibraryId>,
    private val shown: () -> List<KomgaLibraryId>,
) : KomgaApi by inner {
    override val bookApi: KomgaBookApi = HiddenLibrariesBookApi(inner.bookApi, hidden, shown)
    override val seriesApi: KomgaSeriesApi = HiddenLibrariesSeriesApi(inner.seriesApi, hidden, shown)
}

/** Whether [condition] already picks its libraries, series, collection or read list. */
internal fun namesItsScope(condition: Any?): Boolean = when (condition) {
    null -> false
    is KomgaSearchCondition.AllOfSeries -> condition.conditions.any { namesItsScope(it) }
    is KomgaSearchCondition.AnyOfSeries -> condition.conditions.any { namesItsScope(it) }
    is KomgaSearchCondition.AllOfBook -> condition.conditions.any { namesItsScope(it) }
    is KomgaSearchCondition.AnyOfBook -> condition.conditions.any { namesItsScope(it) }
    is KomgaSearchCondition.LibraryId -> condition.operator is KomgaSearchOperator.Is
    is KomgaSearchCondition.SeriesId -> condition.operator is KomgaSearchOperator.Is
    is KomgaSearchCondition.CollectionId, is KomgaSearchCondition.ReadListId -> true
    else -> false
}

private fun notIn(hidden: Set<KomgaLibraryId>) =
    hidden.sortedBy { it.value }.map { KomgaSearchCondition.LibraryId(KomgaSearchOperator.IsNot(it)) }

internal fun withoutHidden(
    condition: KomgaSearchCondition.SeriesCondition?,
    hidden: Set<KomgaLibraryId>,
): KomgaSearchCondition.SeriesCondition? =
    if (hidden.isEmpty() || namesItsScope(condition)) condition
    else KomgaSearchCondition.AllOfSeries(listOfNotNull(condition) + notIn(hidden))

internal fun withoutHidden(
    condition: KomgaSearchCondition.BookCondition?,
    hidden: Set<KomgaLibraryId>,
): KomgaSearchCondition.BookCondition? =
    if (hidden.isEmpty() || namesItsScope(condition)) condition
    else KomgaSearchCondition.AllOfBook(listOfNotNull(condition) + notIn(hidden))

/** "All libraries" ([libraryIds] null or empty) becomes the shown libraries while some are hidden. */
private fun scoped(
    libraryIds: List<KomgaLibraryId>?,
    hidden: Set<KomgaLibraryId>,
    shown: () -> List<KomgaLibraryId>,
): List<KomgaLibraryId>? =
    if (hidden.isEmpty() || !libraryIds.isNullOrEmpty()) libraryIds else shown()

private class HiddenLibrariesBookApi(
    private val inner: KomgaBookApi,
    private val hidden: () -> Set<KomgaLibraryId>,
    private val shown: () -> List<KomgaLibraryId>,
) : KomgaBookApi by inner {
    private fun KomgaBookSearch.visible() = withoutHidden(condition, hidden()).let {
        if (it === condition) this else KomgaBookSearch(it, fullTextSearch)
    }

    override suspend fun getBookList(
        conditionBuilder: BookConditionBuilder,
        fullTextSearch: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaBook> =
        getBookList(KomgaBookSearch(conditionBuilder.toBookCondition(), fullTextSearch), pageRequest)

    override suspend fun getBookList(search: KomgaBookSearch, pageRequest: KomgaPageRequest?): Page<KomeliaBook> =
        inner.getBookList(search.visible(), pageRequest)

    override suspend fun getDownloadedBookList(search: KomgaBookSearch, pageRequest: KomgaPageRequest?) =
        inner.getDownloadedBookList(search.visible(), pageRequest)

    override suspend fun getBooksOnDeck(libraryIds: List<KomgaLibraryId>?, pageRequest: KomgaPageRequest?) =
        inner.getBooksOnDeck(scoped(libraryIds, hidden(), shown), pageRequest)
}

private class HiddenLibrariesSeriesApi(
    private val inner: KomgaSeriesApi,
    private val hidden: () -> Set<KomgaLibraryId>,
    private val shown: () -> List<KomgaLibraryId>,
) : KomgaSeriesApi by inner {
    override suspend fun getSeriesList(
        conditionBuilder: SeriesConditionBuilder,
        fulltextSearch: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaSeries> =
        getSeriesList(KomgaSeriesSearch(conditionBuilder.toSeriesCondition(), fulltextSearch), pageRequest)

    override suspend fun getSeriesList(
        search: KomgaSeriesSearch,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaSeries> = inner.getSeriesList(visible(search), pageRequest)

    override suspend fun getFirstCharacterCounts(search: KomgaSeriesSearch): Map<String, Int>? =
        inner.getFirstCharacterCounts(visible(search))

    private fun visible(search: KomgaSeriesSearch): KomgaSeriesSearch {
        val condition = withoutHidden(search.condition, hidden())
        return if (condition === search.condition) search else KomgaSeriesSearch(condition, search.fullTextSearch)
    }

    override suspend fun getNewSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?,
    ) = inner.getNewSeries(scoped(libraryIds, hidden(), shown), oneshot, deleted, pageRequest)

    override suspend fun getUpdatedSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?,
    ) = inner.getUpdatedSeries(scoped(libraryIds, hidden(), shown), oneshot, deleted, pageRequest)
}
