// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home.edit

import snd.komelia.ui.home.ShelfNames
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import kotlin.time.Duration.Companion.days

fun getDefaultFilters(): List<HomeScreenFilter> {
    return listOf(
        BooksHomeScreenFilter.CustomFilter(
            order = 1,
            label = ShelfNames.KEEP_READING,
            filter = allOfBooks { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } }.toBookCondition(),
            pageRequest = KomgaPageRequest(sort = KomgaSort.KomgaBooksSort.byReadDateDesc())
        ),
        BooksHomeScreenFilter.OnDeck(
            order = 2,
            label = ShelfNames.ON_DECK,
            pageSize = 20,
        ),
        BooksHomeScreenFilter.CustomFilter(
            order = 3,
            label = ShelfNames.RELEASED,
            filter = allOfBooks { releaseDate { isInLast(30.days) } }.toBookCondition(),
            pageRequest = KomgaPageRequest(
                sort = KomgaSort.KomgaBooksSort.byReleaseDateDesc(),
            )
        ),
        BooksHomeScreenFilter.CustomFilter(
            order = 4,
            label = ShelfNames.ADDED_BOOKS,
            filter = allOfBooks {}.toBookCondition(),
            pageRequest = KomgaPageRequest(
                sort = KomgaSort.KomgaBooksSort.byCreatedDateDesc(),
                size = 20
            )
        ),
        SeriesHomeScreenFilter.RecentlyAdded(
            order = 5,
            label = ShelfNames.ADDED_SERIES,
            pageSize = 20,
        ),
        SeriesHomeScreenFilter.RecentlyUpdated(
            order = 6,
            label = ShelfNames.UPDATED_SERIES,
            pageSize = 20,
        ),
        BooksHomeScreenFilter.CustomFilter(
            order = 7,
            label = ShelfNames.READ_BOOKS,
            filter = allOfBooks {
                readStatus { isEqualTo(KomgaReadStatus.READ) }
            }.toBookCondition(),
            pageRequest = KomgaPageRequest(sort = KomgaSort.KomgaBooksSort.byReadDateDesc())
        ),
    ).sortedBy { it.order }
}
