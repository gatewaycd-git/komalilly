// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import androidx.compose.ui.unit.dp
import snd.komelia.AppNotifications
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.ui.fake
import snd.komelia.ui.home.edit.BookFilterEditState
import snd.komelia.ui.home.edit.BookMatchConditionState
import snd.komelia.ui.home.edit.FilterSuggestionOptions
import snd.komelia.ui.home.edit.MatchType
import snd.komelia.ui.home.edit.SeriesFilterEditState
import snd.komelia.ui.home.edit.SeriesMatchConditionState
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.book.MediaProfile
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.KomgaSearchCondition.AuthorMatch
import snd.komga.client.search.KomgaSearchCondition.PosterMatch
import snd.komga.client.search.KomgaSearchOperator
import snd.komga.client.search.KomgaSearchOperator.Is
import snd.komga.client.search.KomgaSearchOperator.IsNot
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * A row of Home that is opened in the editor and saved again, untouched, is the same row. (Leaving the editor saves
 * every row, also those that weren't looked at.)
 */
class HomeRowsKeptTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val options = MutableStateFlow(
        FilterSuggestionOptions(
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
    )
    private val texts: List<KomgaSearchOperator.StringOp> = listOf(
        Is("a"), IsNot("a"), KomgaSearchOperator.Contains("a"), KomgaSearchOperator.DoesNotContain("a"),
        KomgaSearchOperator.BeginsWith("a"), KomgaSearchOperator.DoesNotBeginWith("a"),
        KomgaSearchOperator.EndsWith("a"), KomgaSearchOperator.DoesNotEndWith("a"),
    )
    private val yesAndNo = listOf(KomgaSearchOperator.IsTrue, KomgaSearchOperator.IsFalse)
    private val day = Instant.parse("2026-12-01T00:00:00Z")
    private val dates: List<KomgaSearchOperator.Date> = listOf(
        KomgaSearchOperator.After(day), KomgaSearchOperator.Before(day), KomgaSearchOperator.IsInTheLast(30.days),
        KomgaSearchOperator.IsNotInTheLast(30.days), KomgaSearchOperator.IsNull, KomgaSearchOperator.IsNotNull,
    )

    private fun <T> isOrNot(value: T): List<KomgaSearchOperator.Equality<T>> = listOf(Is(value), IsNot(value))
    private fun <T> orNothing(value: T): List<KomgaSearchOperator.EqualityNullable<T>> =
        listOf(Is(value), IsNot(value), KomgaSearchOperator.IsNullT(), KomgaSearchOperator.IsNotNullT())

    @AfterTest
    fun cleanup() = scope.cancel()

    private fun kept(row: BooksHomeScreenFilter) = BookFilterEditState(
        bookApi = fake(), seriesApi = fake(), readListApi = fake(), appNotifications = AppNotifications(),
        coroutineScope = scope, options = options, cardWidth = MutableStateFlow(100.dp), initialFilter = row,
        initialBooks = emptyList(),
    ).toFilter(row.order)

    private fun kept(row: SeriesHomeScreenFilter) = SeriesFilterEditState(
        seriesApi = fake(), collectionApi = fake(), appNotifications = AppNotifications(),
        coroutineScope = scope, options = options, cardWidth = MutableStateFlow(100.dp), initialFilter = row,
        initialSeries = emptyList(),
    ).toFilter(row.order)

    private fun books(
        condition: KomgaSearchCondition.BookCondition,
        sort: KomgaSort = KomgaSort.KomgaBooksSort.byTitleAsc(),
    ) = BooksHomeScreenFilter.CustomFilter(1, "A row", condition, null, KomgaPageRequest(size = 30, sort = sort))

    private fun series(
        condition: KomgaSearchCondition.SeriesCondition,
        sort: KomgaSort = KomgaSort.KomgaSeriesSort.byTitleAsc(),
    ) = SeriesHomeScreenFilter.CustomFilter(1, "A row", condition, null, KomgaPageRequest(size = 30, sort = sort))

    private val ofBooks: List<KomgaSearchCondition.BookCondition> = buildList {
        texts.forEach { add(KomgaSearchCondition.Title(it)) }
        yesAndNo.forEach { add(KomgaSearchCondition.Deleted(it)); add(KomgaSearchCondition.OneShot(it)) }
        dates.forEach { add(KomgaSearchCondition.ReleaseDate(it)) }
        orNothing("tag").forEach { add(KomgaSearchCondition.Tag(it)) }
        isOrNot(KomgaLibraryId("l")).forEach { add(KomgaSearchCondition.LibraryId(it)) }
        isOrNot(KomgaReadStatus.READ).forEach { add(KomgaSearchCondition.ReadStatus(it)) }
        isOrNot(AuthorMatch("name", "role")).forEach { add(KomgaSearchCondition.Author(it)) }
    }

    private val onlyOfBooks: List<KomgaSearchCondition.BookCondition> = buildList {
        isOrNot(MediaProfile.PDF).forEach { add(KomgaSearchCondition.MediaProfile(it)) }
        isOrNot(KomgaMediaStatus.ERROR).forEach { add(KomgaSearchCondition.MediaStatus(it)) }
        isOrNot(PosterMatch(null, true)).forEach { add(KomgaSearchCondition.Poster(it)) }
        isOrNot(KomgaSeriesId("s")).forEach { add(KomgaSearchCondition.SeriesId(it)) }
        isOrNot(KomgaReadListId("r")).forEach { add(KomgaSearchCondition.ReadListId(it)) }
        listOf(Is(1f), IsNot(1f), KomgaSearchOperator.GreaterThan(1f), KomgaSearchOperator.LessThan(1f))
            .forEach { add(KomgaSearchCondition.NumberSort(it)) }
    }

    /** "Equals" can't be, by the client library: with it, the row failed, and the changes to all rows were lost. */
    @Test
    fun everyWayToLookAtATitleThatIsOfferedCanBeKept() {
        for (op in StringOpState.Op.offered) {
            val state = StringOpState().also { it.setOp(op); it.setValue("a") }
            val condition = KomgaSearchCondition.Title(state.toSearchOperator()!!)
            val text = Json.encodeToString(KomgaSearchCondition.BookCondition.serializer(), condition)
            assertEquals(op.name.lowercase(), text.substringAfter("\"operator\":\"").substringBefore('"').lowercase())
        }
    }

    /** Its last condition taken away: the books and series of before stayed, as nothing was told of the change. */
    @Test
    fun aGroupWithoutConditionsIsToldOfToo() = runBlocking<Unit> {
        val books = BookMatchConditionState(
            MatchType.All, options, fake(), fake(), fake(), AppNotifications(), scope,
        )
        val series = SeriesMatchConditionState(MatchType.All, options, fake(), fake(), AppNotifications(), scope)
        assertNotNull(withTimeoutOrNull(2.seconds) { books.bookChangeFlow.first() }, "books")
        assertNotNull(withTimeoutOrNull(2.seconds) { series.seriesChangeFlow.first() }, "series")
    }

    @Test
    fun conditionsOfBooks() {
        val conditions = ofBooks + onlyOfBooks
        val nested = KomgaSearchCondition.AllOfBook(
            listOf(
                KomgaSearchCondition.AnyOfBook(conditions.take(2)),
                KomgaSearchCondition.AllOfBook(conditions.take(1)),
            )
        )

        val changed = (conditions + nested).map(::books).mapNotNull { row ->
            val after = kept(row) as BooksHomeScreenFilter.CustomFilter
            if (words(after.filter) == words(row.filter)) null else "${row.filter} became ${after.filter}"
        }
        assertEquals("", changed.joinToString("\n"))
    }

    @Test
    fun conditionsOfSeries() {
        val conditions: List<KomgaSearchCondition.SeriesCondition> = buildList {
            texts.forEach { add(KomgaSearchCondition.Title(it)); add(KomgaSearchCondition.TitleSort(it)) }
            yesAndNo.forEach {
                add(KomgaSearchCondition.Deleted(it)); add(KomgaSearchCondition.OneShot(it))
                add(KomgaSearchCondition.Complete(it))
            }
            dates.forEach { add(KomgaSearchCondition.ReleaseDate(it)) }
            orNothing("tag").forEach {
                add(KomgaSearchCondition.Tag(it)); add(KomgaSearchCondition.Genre(it))
                add(KomgaSearchCondition.SharingLabel(it))
            }
            isOrNot("text").forEach { add(KomgaSearchCondition.Publisher(it)); add(KomgaSearchCondition.Language(it)) }
            isOrNot(KomgaLibraryId("l")).forEach { add(KomgaSearchCondition.LibraryId(it)) }
            isOrNot(KomgaReadStatus.READ).forEach { add(KomgaSearchCondition.ReadStatus(it)) }
            isOrNot(AuthorMatch("name", "role")).forEach { add(KomgaSearchCondition.Author(it)) }
            isOrNot(KomgaSeriesStatus.ENDED).forEach { add(KomgaSearchCondition.SeriesStatus(it)) }
            isOrNot(KomgaCollectionId("c")).forEach { add(KomgaSearchCondition.CollectionId(it)) }
            listOf(
                Is(1), IsNot(1), KomgaSearchOperator.GreaterThan(1), KomgaSearchOperator.LessThan(1),
                KomgaSearchOperator.IsNullT(), KomgaSearchOperator.IsNotNullT(),
            ).forEach { add(KomgaSearchCondition.AgeRating(it)) }
        }

        val changed = conditions.map(::series).mapNotNull { row ->
            val after = kept(row) as SeriesHomeScreenFilter.CustomFilter
            if (words(after.filter) == words(row.filter)) null else "${row.filter} became ${after.filter}"
        }
        assertEquals("", changed.joinToString("\n"))
    }

    @Test
    fun orders() {
        val any = KomgaSearchCondition.LibraryId(Is(KomgaLibraryId("l")))
        val booksOrders = KomgaSort.KomgaBooksSort.let {
            listOf(
                it.byTitleDesc(), it.byCreatedDateDesc(), it.bySeriesTitleDesc(), it.byPagesCountDesc(),
                it.byReleaseDateDesc(), it.byLastModifiedDateDesc(), it.byNumberDesc(), it.byReadDateDesc(),
            )
        }
        val seriesOrders = KomgaSort.KomgaSeriesSort.let {
            listOf(
                it.byTitleDesc(), it.byCreatedDateDesc(), it.byLastModifiedDateDesc(), it.byReleaseDateDesc(),
                it.byBooksCountDesc(),
            )
        }

        val changed = booksOrders.mapNotNull { sort ->
            val after = kept(books(any, sort)) as BooksHomeScreenFilter.CustomFilter
            changed(sort, after.pageRequest!!)
        } + seriesOrders.mapNotNull { sort ->
            val after = kept(series(any, sort)) as SeriesHomeScreenFilter.CustomFilter
            changed(sort, after.pageRequest!!)
        }
        assertEquals("", changed.joinToString("\n"))
    }

    /** "Is nothing" and "is something" have no equals: by name, without where they are in memory. */
    private fun words(condition: Any?) = condition.toString().replace(Regex("@[0-9a-f]+"), "")
    private fun changed(sort: KomgaSort, after: KomgaPageRequest): String? {
        val before = listOf(sort).said()
        return if (after.said() == before) null else "$before became ${after.said()}"
    }

    private fun KomgaPageRequest.said() = listOf(sort).said()
    private fun List<KomgaSort>.said() = flatMap { sort -> sort.orders.map { "${it.property} ${it.direction}" } }
}
