// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.db.plain
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every filter and every order the screens can ask the device's own data for, on two libraries with details of all
 * kinds: what is found has to be what a plain look at each book or series finds. The questions are the ones
 * [SameAnswersLiveTest] puts to a real Komga too.
 */
class OfflineSearchTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val temp: File = createTempDirectory("komalilly-search").toFile()
    private val api = checkNotNull(env.offline.localKomgaApi)
    private val all = KomgaPageRequest(unpaged = true)

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun add(name: String, books: List<String>): KomgaLibraryId = runBlocking {
        val folder = temp.resolve(name)
        SearchQuestions.write(folder, books)
        val id = (env.offline.localLibraries!!.add(PlatformFile(folder), name) as AddResult.Added).libraryId
        env.eventually("$name is scanned") {
            val row = repos.localLibraryRepository.find(id)
            row?.lastScanDate != null && row.status == LocalLibraryStatus.READY
        }
        id
    }

    private fun libraries(): SearchQuestions = runBlocking {
        SearchQuestions(api, add("Comics", SearchQuestions.COMICS), add("Shorts", SearchQuestions.SHORTS))
            .also { it.fillInTheDetails() }
    }

    @Test
    fun seriesFiltersFindWhatTheyShould() = runBlocking {
        with(libraries()) { check(aboutSeries(), { series(it) }, series().content) { it.name } }
    }

    @Test
    fun bookFiltersFindWhatTheyShould() = runBlocking {
        with(libraries()) { check(aboutBooks(), { books(it) }, books().content) { it.name } }
    }

    /** All the questions are asked before anything is said, so one run shows every wrong answer. */
    private suspend fun <Q, T> check(
        questions: List<Triple<String, Q, (T) -> Boolean>>,
        ask: suspend (Q) -> snd.komga.client.common.Page<T>,
        everything: List<T>,
        name: (T) -> String,
    ) {
        val wrong = questions.mapNotNull { (what, question, isMeant) ->
            val expected = everything.filter(isMeant).map(name).sorted()
            val answer = ask(question)
            val found = answer.content.map(name).sorted()
            when {
                found != expected -> "$what: found $found, should be $expected"
                answer.totalElements != expected.size -> "$what: said to be ${answer.totalElements} of ${expected.size}"
                else -> null
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun seriesAreInTheOrderAskedFor() = runBlocking {
        val shelves = libraries()
        val sorts = KomgaSort.KomgaSeriesSort
        suspend fun names(sort: KomgaSort) =
            api.seriesApi.getSeriesList(allOfSeries { }, null, KomgaPageRequest(unpaged = true, sort = sort)).content

        val everything = shelves.series().content
        val byTitle = everything.sortedBy { it.metadata.titleSort.let(::plain) }.map { it.name }
        assertEquals(byTitle, names(sorts.byTitleAsc()).map { it.name })
        assertEquals(byTitle.reversed(), names(sorts.byTitleDesc()).map { it.name })
        assertEquals(everything.map { it.booksCount }.sorted(), names(sorts.byBooksCountAsc()).map { it.booksCount })
        assertEquals(everything.map { it.name.let(::plain) }.sorted(),
            names(sorts.byFolderNameAsc()).map { it.name.let(::plain) })
        val dates = names(sorts.byReleaseDateDesc()).mapNotNull { it.booksMetadata.releaseDate }
        assertEquals(dates.sortedDescending(), dates)
        assertEquals(4, dates.size + 1, "Bone, akira and Zot have a date")
        val changed = names(sorts.byLastModifiedDateAsc()).map { it.lastModified }
        assertEquals(changed.sorted(), changed)
        val added = names(sorts.byCreatedDateDesc()).map { it.created }
        assertEquals(added.sortedDescending(), added)
    }

    @Test
    fun booksAreInTheOrderAskedFor() = runBlocking {
        val shelves = libraries()
        val sorts = KomgaSort.KomgaBooksSort
        suspend fun sorted(sort: KomgaSort) =
            api.bookApi.getBookList(allOfBooks { }, null, KomgaPageRequest(unpaged = true, sort = sort)).content

        val everything = shelves.books().content
        assertEquals(everything.map { it.metadata.title.let(::plain) }.sorted(),
            sorted(sorts.byTitleAsc()).map { it.metadata.title.let(::plain) })
        assertEquals(everything.map { it.name.let(::plain) }.sortedDescending(),
            sorted(sorts.byFileNameDesc()).map { it.name.let(::plain) })
        assertEquals(everything.map { it.media.pagesCount }.sorted(),
            sorted(sorts.byPagesCountAsc()).map { it.media.pagesCount })
        assertEquals(everything.map { it.metadata.numberSort }.sorted(),
            sorted(sorts.byNumberAsc()).map { it.metadata.numberSort })
        val bySeries = sorted(shelves.bookOrders.getValue("series and number"))
        assertEquals(everything.sortedWith(
            compareBy<KomeliaBook> { it.seriesTitle.let(::plain) }.thenBy { it.metadata.numberSort }
        ).map { it.name }, bySeries.map { it.name })
        val read = sorted(sorts.byReadDateDesc()).mapNotNull { it.readProgress?.readDate }
        assertEquals(3, read.size)
        assertEquals(read.sortedDescending(), read)
    }

    @Test
    fun aSearchLooksInTitlesAndTakesSignsAsTheyAre() = runBlocking {
        val shelves = libraries()
        suspend fun seriesFor(text: String) =
            api.seriesApi.getSeriesList(allOfSeries { }, text, all).content.map { it.name }.sorted()

        suspend fun booksFor(text: String) =
            api.bookApi.getBookList(allOfBooks { }, text, all).content.map { it.name }.sorted()

        assertEquals(listOf("Bone"), seriesFor("bon"))
        assertEquals(listOf("Bone 01", "Bone 02", "Bone 03"), booksFor("BONE"))
        assertEquals(listOf("100% Wolf"), seriesFor("100%"), "the percent sign is part of the title")
        assertEquals(listOf("100% Wolf 1"), booksFor("100%"))
        assertEquals(emptyList(), seriesFor("B_ne"))
        assertEquals(listOf("Élan"), seriesFor("elan"), "accents don't have to be typed")
        assertEquals(listOf("Élan 1"), booksFor("ÉLAN"))
    }

    @Test
    fun aListComesInPages() = runBlocking {
        val shelves = libraries()
        val sort = KomgaSort.KomgaBooksSort.byTitleAsc()
        val pages = (0..3).map { index ->
            api.bookApi.getBookList(allOfBooks { }, null, KomgaPageRequest(pageIndex = index, size = 4, sort = sort))
        }
        assertEquals(listOf(4, 4, 2, 0), pages.map { it.content.size })
        assertEquals(setOf(10), pages.map { it.totalElements }.toSet())
        assertEquals(setOf(3), pages.map { it.totalPages }.toSet())
        assertEquals(listOf(false, false, true), pages.take(3).map { it.last })
        val everything = shelves.books().content.map { it.id }.toSet<KomgaBookId>()
        assertEquals(everything, pages.flatMap { it.content }.map { it.id }.toSet<KomgaBookId>())
    }

    /** A file that can't be read is of no known kind: Komga lists it under "is not PDF", and so does the device. */
    @Test
    fun aBookOfNoKnownKindIsNotAPdf() = runBlocking {
        temp.resolve("Odd/Odd").mkdirs()
        temp.resolve("Odd/Odd/Odd 01.cbz").writeText("no archive at all")
        val added = env.offline.localLibraries!!.add(PlatformFile(temp.resolve("Odd")), "Odd")
        val id = (added as AddResult.Added).libraryId
        env.eventually("scanned") { repos.localLibraryRepository.find(id)?.lastScanDate != null }

        val everything = api.bookApi.getBookList(allOfBooks { }).content
        assertEquals(listOf(null), everything.map { it.media.mediaProfile })
        val notPdf = api.bookApi.getBookList(allOfBooks { mediaProfile { isNotEqualTo(MediaProfile.PDF) } }).content
        assertEquals(everything.map { it.id }, notPdf.map { it.id })
        val pdf = api.bookApi.getBookList(allOfBooks { mediaProfile { isEqualTo(MediaProfile.PDF) } }).content
        assertEquals(emptyList(), pdf)
    }

    @Test
    fun theFilterListsHoldEachThingOnce() = runBlocking {
        val shelves = libraries()
        val (comics, shorts) = shelves.comics to shelves.shorts
        val lists = api.referentialApi
        fun same(expected: List<String>, found: List<String>) =
            assertEquals(expected.map { it.lowercase() }.sorted(), found.map { it.lowercase() })

        same(listOf("Fantasy", "humor", "Science Fiction"), lists.getGenres().distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() })
        same(listOf("humor"), lists.getGenres(listOf(shorts)))
        same(listOf("Black and White", "Dragons"), lists.getSeriesTags())
        same(listOf("Black and White", "Dragons"), lists.getSeriesTags(libraryId = comics))
        same(listOf("First Issue", "Neo-Tokyo"), lists.getBookTags())
        same(listOf("First Issue"), lists.getBookTags(libraryIds = listOf(shorts)))
        same(listOf("First Issue"), lists.getBookTags(seriesId = shelves.series("Bone").id))
        same(listOf("Black and White", "Dragons", "First Issue", "Neo-Tokyo"), lists.getTags())
        same(listOf("First Issue"), lists.getTags(listOf(shorts)))
        same(listOf("en", "ja"), lists.getLanguages())
        same(listOf("en"), lists.getLanguages(listOf(shorts)))
        same(listOf("Cartoon Books", "Eclipse", "Kodansha"), lists.getPublishers())
        same(listOf("Eclipse"), lists.getPublishers(listOf(shorts)))
        same(listOf("Friends", "Kids"), lists.getSharingLabels())
        same(listOf("Friends"), lists.getSharingLabels(listOf(shorts)))
        assertEquals(listOf("None", "12", "18"), lists.getAgeRatings())
        assertEquals(listOf("None"), lists.getAgeRatings(listOf(shorts)))
        assertEquals(listOf("1991", "1984", "1982"), lists.getSeriesReleaseDates())
        assertEquals(listOf("1984"), lists.getSeriesReleaseDates(listOf(shorts)))
        same(listOf("Jeff Smith", "Katsuhiro Otomo", "Scott McCloud", "Steve Hamaker"), lists.getAuthorsNames())
        same(listOf("Jeff Smith"), lists.getAuthorsNames("SMITH"))
        same(listOf("colorist", "penciller", "writer"), lists.getAuthorsRoles())
        fun names(page: snd.komga.client.common.Page<KomgaAuthor>) = page.content.map { it.name }
        val writers = lists.getAuthors(role = "writer", pageRequest = all)
        assertEquals(listOf("Jeff Smith", "Katsuhiro Otomo"), names(writers))
        assertEquals(listOf("Scott McCloud"), names(lists.getAuthors(libraryIds = listOf(shorts), pageRequest = all)))
        assertEquals(listOf("Jeff Smith", "Steve Hamaker"),
            names(lists.getAuthors(seriesId = shelves.series("Bone").id, pageRequest = all)))
        assertEquals(listOf("Jeff Smith"), names(lists.getAuthors(search = "SMITH", pageRequest = all)))
    }
}
