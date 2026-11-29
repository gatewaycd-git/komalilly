// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

package snd.komelia.ui.home

import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId

/** The book you're reading now and the next few books of its series, for the top of Home. */
data class HomeHero(val book: KomeliaBook, val upNext: List<KomeliaBook>)

/**
 * The next [count] books of a series after [numberSort], asked for as just those (the whole series was before).
 * Komga counts the book at [numberSort] as "greater than" it too, so one more is asked for and that one left out.
 */
suspend fun KomgaBookApi.upNextAfter(seriesId: KomgaSeriesId, numberSort: Float, count: Int): List<KomeliaBook> =
    getBookList(
        search = KomgaBookSearch(
            allOfBooks {
                seriesId { isEqualTo(seriesId) }
                numberSort { greaterThan(numberSort) }
            }.toBookCondition()
        ),
        pageRequest = KomgaPageRequest(size = count + 1, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
    ).content.filter { it.metadata.numberSort > numberSort }.take(count)
