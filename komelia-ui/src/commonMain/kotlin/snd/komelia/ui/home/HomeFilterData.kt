// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries

sealed interface HomeFilterData {
    val filter: HomeScreenFilter

    /** fork: the last load of this shelf failed; what it shows (if anything) is from the load before */
    val failed: Boolean
}

data class SeriesFilterData(
    val series: List<KomeliaSeries>,
    override val filter: SeriesHomeScreenFilter,
    override val failed: Boolean = false,
) : HomeFilterData

data class BookFilterData(
    val books: List<KomeliaBook>,
    override val filter: BooksHomeScreenFilter,
    override val failed: Boolean = false,
) : HomeFilterData
