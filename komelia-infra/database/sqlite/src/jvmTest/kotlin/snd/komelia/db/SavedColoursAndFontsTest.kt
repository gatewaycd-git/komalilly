// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import snd.komelia.color.BookColorLevels
import snd.komelia.color.ColorCorrectionType
import snd.komelia.color.ColorCurveBookPoints
import snd.komelia.color.ColorCurvePoints
import snd.komelia.color.ColorCurvePreset
import snd.komelia.color.ColorLevelChannels
import snd.komelia.color.ColorLevelsConfig
import snd.komelia.color.ColorLevelsPreset
import snd.komelia.color.CurvePoint
import snd.komelia.color.CurvePointType
import snd.komelia.db.color.ExposedBookColorCorrectionRepository
import snd.komelia.db.color.ExposedColorCurvesPresetRepository
import snd.komelia.db.color.ExposedColorLevelsPresetRepository
import snd.komelia.db.finddetails.ExposedFindDetailsCopiesRepository
import snd.komelia.db.fonts.ExposedUserFontsRepository
import snd.komelia.db.homescreen.ExposedHomeScreenFilterRepository
import snd.komelia.fonts.UserFont
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort.KomgaBooksSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the reader's colour settings, added fonts, Home's rows and Find details keep, read again after a restart. */
class SavedColoursAndFontsTest {
    private val temp: File = createTempDirectory("komalilly-colours-test").toFile()
    private val book = KomgaBookId("book")
    private val other = KomgaBookId("other")

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    /** The database as the app opens it on each start. */
    private fun app() = KomeliaDatabase(temp.path).app

    /** Every number another, so that none can be taken for its neighbour. */
    private fun curves(from: Float): ColorCurvePoints {
        fun points(at: Float) = listOf(
            CurvePoint(from + at, from + at + 0.01f, CurvePointType.SMOOTH),
            CurvePoint(from + at + 0.02f, from + at + 0.03f, CurvePointType.CORNER),
        )
        return ColorCurvePoints(points(0.1f), points(0.2f), points(0.3f), points(0.4f))
    }

    private fun levels(from: Float): ColorLevelChannels {
        fun config(at: Float) = ColorLevelsConfig(
            lowInput = from + at, highInput = from + at + 0.01f, lowOutput = from + at + 0.02f,
            highOutput = from + at + 0.03f, gamma = from + at + 0.04f,
        )
        return ColorLevelChannels(config(0.1f), config(0.2f), config(0.3f), config(0.4f))
    }

    @Test
    fun aBooksColoursAreItsOwnAndAreSaved() = runBlocking {
        with(ExposedBookColorCorrectionRepository(app())) {
            assertNull(getCurrentType(book).first())
            assertNull(getCurve(book).first())
            assertNull(getLevels(book).first())

            setCurrentType(book, ColorCorrectionType.COLOR_CURVES)
            setCurrentType(book, ColorCorrectionType.COLOR_LEVELS)
            saveCurve(ColorCurveBookPoints(book, curves(0f)))
            saveLevels(BookColorLevels(book, levels(0f)))
            setCurrentType(other, ColorCorrectionType.COLOR_CURVES)
            saveCurve(ColorCurveBookPoints(other, curves(0.5f)))
            saveLevels(BookColorLevels(other, levels(0.5f)))
        }
        with(ExposedBookColorCorrectionRepository(app())) {
            assertEquals(ColorCorrectionType.COLOR_LEVELS, getCurrentType(book).first())
            assertEquals(curves(0f), getCurve(book).first()?.channels)
            assertEquals(levels(0f), getLevels(book).first()?.channels)

            deleteCurve(book)
            assertNull(getCurve(book).first())
            assertEquals(levels(0f), getLevels(book).first()?.channels, "the levels are another setting")
            deleteSettings(book)
        }
        with(ExposedBookColorCorrectionRepository(app())) {
            assertNull(getCurrentType(book).first())
            assertNull(getLevels(book).first())
            assertEquals(ColorCorrectionType.COLOR_CURVES, getCurrentType(other).first(), "the other book has its own")
            assertEquals(curves(0.5f), getCurve(other).first()?.channels)
            deleteLevels(other)
            assertNull(getLevels(other).first())
        }
    }

    /** The reader draws with what is set while it is open. */
    @Test
    fun anOpenBookIsToldOfItsNewColours() = runBlocking {
        withTimeout(10_000) {
            val colours = ExposedBookColorCorrectionRepository(app())
            val types = follow(colours.getCurrentType(book))
            val curve = follow(colours.getCurve(book))
            val level = follow(colours.getLevels(book))
            // a change made while an open book still reads what there was isn't told apart from it
            while (types.isEmpty() || curve.isEmpty() || level.isEmpty()) delay(10)

            colours.setCurrentType(other, ColorCorrectionType.COLOR_CURVES)
            colours.setCurrentType(book, ColorCorrectionType.COLOR_LEVELS)
            colours.saveCurve(ColorCurveBookPoints(book, curves(0f)))
            colours.saveLevels(BookColorLevels(book, levels(0f)))
            // each is told before the next: of two at once, a busy computer only sees the last
            while (types.size < 2 || curve.size < 2 || level.size < 2) delay(10)
            colours.deleteSettings(book)
            while (types.size < 3 || curve.size < 3 || level.size < 3) delay(10)
            assertEquals(listOf(null, ColorCorrectionType.COLOR_LEVELS, null), types.toList())
            assertEquals(listOf(null, curves(0f), null), curve.map { it?.channels })
            assertEquals(listOf(null, levels(0f), null), level.map { it?.channels })
            coroutineContext.cancelChildren()
        }
    }

    /** What [changes] says from now on, one after the other. */
    private fun <T> CoroutineScope.follow(changes: Flow<T>): List<T> {
        val told = CopyOnWriteArrayList<T>()
        launch { changes.collect { told.add(it) } }
        return told
    }

    @Test
    fun savedColourPresetsStayUntilTheyAreDeleted() = runBlocking {
        with(ExposedColorCurvesPresetRepository(app())) {
            savePreset(ColorCurvePreset("Old paper", curves(0f)))
            savePreset(ColorCurvePreset("Night", curves(0.1f)))
            savePreset(ColorCurvePreset("Old paper", curves(0.5f)))
        }
        with(ExposedColorLevelsPresetRepository(app())) {
            savePreset(ColorLevelsPreset("Old paper", levels(0f)))
            savePreset(ColorLevelsPreset("Night", levels(0.1f)))
            savePreset(ColorLevelsPreset("Old paper", levels(0.5f)))
        }
        with(ExposedColorCurvesPresetRepository(app())) {
            val both = mapOf("Old paper" to curves(0.5f), "Night" to curves(0.1f))
            assertEquals(both, getPresets().associate { it.name to it.points })
            deletePreset(getPresets().first { it.name == "Night" })
            assertEquals(listOf("Old paper"), getPresets().map { it.name })
        }
        with(ExposedColorLevelsPresetRepository(app())) {
            val both = mapOf("Old paper" to levels(0.5f), "Night" to levels(0.1f))
            assertEquals(both, getPresets().associate { it.name to it.channels })
            deletePreset(getPresets().first { it.name == "Night" })
            assertEquals(listOf("Old paper"), getPresets().map { it.name })
        }
    }

    @Test
    fun addedFontsAreSaved() = runBlocking {
        val path = Path(temp.path, "fonts", "Ünïcode Sans.ttf")
        with(ExposedUserFontsRepository(app())) {
            putFont(UserFont("Ünïcode Sans", Path(temp.path, "elsewhere.ttf")))
            putFont(UserFont("Ünïcode Sans", path))
            putFont(UserFont("Other", Path(temp.path, "other.ttf")))
        }
        with(ExposedUserFontsRepository(app())) {
            assertEquals(setOf("Ünïcode Sans", "Other"), getAllFonts().map { it.name }.toSet())
            assertEquals(path, getFont("Ünïcode Sans")?.path)
            assertNull(getFont("never added"))
            deleteFont(checkNotNull(getFont("Other")))
            assertEquals(listOf("Ünïcode Sans"), getAllFonts().map { it.name })
        }
    }

    /** What a series was before Find details changed it, kept for "Undo". */
    @Test
    fun findDetailsKeepsACopyPerServerSeriesAndKind() = runBlocking {
        with(ExposedFindDetailsCopiesRepository(app())) {
            put("https://one", "series", "details", "first")
            put("https://one", "series", "details", "{\"title\":\"“Quoted” ü\"}")
            put("https://two", "series", "details", "on the other server")
            put("https://one", "series", "cover", "its cover")
        }
        with(ExposedFindDetailsCopiesRepository(app())) {
            assertEquals("{\"title\":\"“Quoted” ü\"}", get("https://one", "series", "details"))
            delete("https://one", "series", "details")
            assertNull(get("https://one", "series", "details"))
            assertEquals("on the other server", get("https://two", "series", "details"))
            assertEquals("its cover", get("https://one", "series", "cover"))
        }
    }

    @Test
    fun homesRowsAreSavedInTheirOrder() = runBlocking {
        val rows = listOf(
            SeriesHomeScreenFilter.CustomFilter(
                order = 2, label = "Unread “Bone”",
                filter = allOfSeries { library { isEqualTo(KomgaLibraryId("lib")) } }.toSeriesCondition(),
                textSearch = "bone", hidden = true,
            ),
            BooksHomeScreenFilter.CustomFilter(
                order = 1, label = "New books",
                filter = allOfBooks { library { isEqualTo(KomgaLibraryId("lib")) } }.toBookCondition(),
                pageRequest = KomgaPageRequest(sort = KomgaBooksSort.byCreatedDateDesc(), size = 7),
            ),
        )
        with(ExposedHomeScreenFilterRepository(app())) {
            assertNull(getFilters(), "a new install has none of its own: the usual rows are shown")
            putFilters(rows.take(1))
            putFilters(rows)
        }
        // as they are written: an order of the client's can't be compared with another
        fun written(all: List<HomeScreenFilter>?) = Json.encodeToString(all)
        assertEquals(written(rows.reversed()), written(ExposedHomeScreenFilterRepository(app()).getFilters()))
    }
}
