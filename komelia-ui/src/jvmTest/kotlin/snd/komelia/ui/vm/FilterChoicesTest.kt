// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.ui.book.BooksFilterState
import snd.komelia.ui.book.BooksFilterState.BooksSort
import snd.komelia.ui.fake
import snd.komelia.ui.library.LibrarySeriesTabState.SeriesSort
import snd.komelia.ui.series.SeriesFilter
import snd.komelia.ui.series.SeriesFilterState
import snd.komelia.ui.series.SeriesFilterState.TagExclusionMode
import snd.komelia.ui.series.SeriesFilterState.TagInclusionMode
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Each choice in the filters: what it asks of Komga, and that taken back it leaves nothing behind. */
class FilterChoicesTest {
    private val libraries = MutableStateFlow(listOf(KomgaLibraryId("l1")))
    private val writer = KomgaAuthor("Ann", "writer")
    private val inker = KomgaAuthor("Ann", "inker")
    private val askedOf = mutableSetOf<String>()

    /** Komga's lists of what there is to choose from. */
    private val referentialApi = fake<KomgaReferentialApi> { method, args ->
        val name = method.name.substringBefore('-')
        askedOf += args.filterIsInstance<List<*>>().flatten().map { it.toString() }
        suspending(args) {
            when (name) {
                "getAuthors" -> TestData.page(listOf(writer, inker))
                "getSeriesReleaseDates" -> listOf("2020")
                "getAgeRatings" -> listOf("None", "12")
                else -> listOf("${name.removePrefix("get")} 1")
            }
        }
    }

    private fun series() = SeriesFilterState(
        SeriesFilter.DEFAULT.sortOrder, libraries, referentialApi, AppNotifications(),
    )

    private fun books() = BooksFilterState(MutableStateFlow(null), referentialApi, AppNotifications(), libraries)

    private fun SeriesFilterState.asks() =
        allOfSeries { state.value.addConditionTo(this) }.toSeriesCondition().toString()

    private fun BooksFilterState.asks(): String {
        val filter = state.value
        return filter.withExtraConditions(allOfBooks { filter.addConditionTo(this) }.toBookCondition()).toString()
    }

    /** [choose] once: [asks] has every one of [words]; and again until it is as it was. */
    private fun check(
        asks: () -> String, isChanged: () -> Boolean, times: Int, words: List<String>, choose: () -> Unit,
    ) {
        val nothing = asks()
        choose()
        for (word in words) assertTrue(word in asks(), "$word is not in ${asks()}")
        assertTrue(isChanged())
        repeat(times - 1) { choose() }
        assertEquals(nothing, asks(), "taken back")
        assertFalse(isChanged(), "taken back: $words")
    }

    @Test
    fun `each choice of the series' filters`() = runBlocking {
        val filter = series()
        filter.initialize()
        filter.onAuthorsSearch("An")
        assertEquals(setOf("l1"), askedOf)
        assertEquals("Genres 1" to "Tags 1", filter.genresOptions.single() to filter.tagOptions.single())
        fun check(times: Int, vararg words: String, choose: () -> Unit) =
            check({ filter.asks() }, { filter.isChanged }, times, words.toList(), choose)

        check(2, "UNREAD") { filter.onReadStatusSelect(KomgaReadStatus.UNREAD) }
        check(2, "ENDED") { filter.onPublicationStatusSelect(KomgaSeriesStatus.ENDED) }
        check(2, "Image") { filter.onPublisherSelect("Image") }
        check(2, "fr") { filter.onLanguageSelect("fr") }
        check(2, "12") { filter.onAgeRatingSelect("12") }
        check(2, "AgeRating", "IsNull") { filter.onAgeRatingSelect("None") }
        check(2, "2019-12-31", "2021-01-01") { filter.onReleaseDateSelect("2020") }
        check(2, "Ann") { filter.onAuthorSelect(writer) }
        check(3, "Genre", "Horror") { filter.onGenreSelect("Horror") }
        check(3, "Tag", "Cats") { filter.onTagSelect("Cats") }
        check(3, "Complete", "IsTrue") { filter.onCompletionToggle() }
        check(3, "OneShot", "IsTrue") { filter.onFormatToggle() }
    }

    @Test
    fun `each choice of the books' filters`() = runBlocking {
        val filter = books()
        filter.initialize()
        assertEquals(listOf(writer), filter.authorsOptions, "each name once")
        fun check(times: Int, vararg words: String, choose: () -> Unit) =
            check({ filter.asks() }, { filter.isChanged }, times, words.toList(), choose)

        check(2, "READ") { filter.onReadStatusSelect(KomgaReadStatus.READ) }
        check(2, "Ann") { filter.onAuthorSelect(writer) }
        check(2, "2019-12-31", "2021-01-01") { filter.onReleaseDateSelect("2020") }
        check(3, "Tag", "Cats") { filter.onTagSelect("Cats") }
        check(3, "OneShot", "IsTrue") { filter.onFormatToggle() }
    }

    @Test
    fun `chosen twice a genre or tag is left out, by any of them or only by all`() {
        val filter = series()
        filter.onGenreSelect("Horror")
        filter.onTagSelect("Cats")
        assertTrue(filter.asks().contains("AllOfSeries") && "IsNot" !in filter.asks(), filter.asks())
        filter.onInclusionModeChange(TagInclusionMode.INCLUDE_IF_ANY_MATCH)
        assertTrue("AnyOfSeries" in filter.asks(), filter.asks())
        filter.onGenreSelect("Horror")
        filter.onTagSelect("Cats")
        assertTrue("IsNot" in filter.asks() && "AnyOfSeries" !in filter.asks(), filter.asks())
        filter.onExclusionModeChange(TagExclusionMode.EXCLUDE_IF_ALL_MATCH)
        assertTrue("IsNot" in filter.asks() && "AnyOfSeries" in filter.asks(), filter.asks())

        val ofBooks = books()
        ofBooks.onTagSelect("Cats")
        ofBooks.onTagSelect("Cats")
        ofBooks.onExclusionModeChange(TagExclusionMode.EXCLUDE_IF_ALL_MATCH)
        assertTrue("IsNot" in ofBooks.asks() && "AnyOfBook" in ofBooks.asks(), ofBooks.asks())
        ofBooks.resetTagFilters()
        assertFalse(ofBooks.isChanged)
    }

    @Test
    fun `clearing the filters keeps the search and the order`() {
        val ofSeries = series()
        ofSeries.onSearchTermChange("tall")
        ofSeries.onSortOrderChange(SeriesSort.entries.last())
        ofSeries.onGenreSelect("Horror")
        ofSeries.clearFilters()
        assertEquals("tall", ofSeries.state.value.searchTerm)
        assertEquals(SeriesSort.entries.last(), ofSeries.state.value.sortOrder)
        assertEquals(emptyList(), ofSeries.state.value.includeGenres)
        ofSeries.reset()
        assertFalse(ofSeries.isChanged)

        val ofBooks = books()
        ofBooks.onSearchTermChange("tall")
        ofBooks.onSortOrderChange(BooksSort.TITLE_DESC)
        ofBooks.onTagSelect("Cats")
        ofBooks.clearFilters()
        assertEquals("tall" to BooksSort.TITLE_DESC, ofBooks.state.value.let { it.searchTerm to it.sortOrder })
        assertEquals(emptyList(), ofBooks.state.value.includeTags)
    }
}
