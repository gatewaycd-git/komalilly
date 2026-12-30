// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package app.komalilly.baselineprofile

import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

private const val TAG = "KomalillyProfile"
private const val WAIT = 15_000L

/**
 * The way through the app whose code the baseline profile makes fast from the first start: Home, Browse, a series, a
 * comic, a PDF and an EPUB. The device must be signed in to the test server (127.0.0.1:25601, see
 * Tools/komalilly-screen-driver) with its "Pressed Flowers" library. A part that can't be reached is said in the log
 * and left out; the rest still counts, so one missing book doesn't lose the whole recording.
 *
 * Arguments (adb shell am instrument -e ...): `app` the package (app.komalilly.meadow, the F-Droid test copy),
 * `series` the comic series.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val args = InstrumentationRegistry.getArguments()
    private val app = args.getString("app") ?: "app.komalilly.meadow"
    private val series = args.getString("series") ?: "Lantern Harbor"

    @Test
    fun generate() = rule.collect(packageName = app, maxIterations = 3, stableIterations = 2) {
        pressHome()
        startActivityAndWait()
        part("home") { home() }
        part("browse") { browse() }
        part("comic") { read(series, "$series 01", pages = 6) }
        part("pdf") { read("Pdf Pages", "Pdf Pages 01", pages = 3) }
        part("epub") { read("Garden Notes", "Garden Notes", pages = 3) }    // its title is the one inside the file
    }

    private fun MacrobenchmarkScope.part(name: String, walk: MacrobenchmarkScope.() -> Unit) {
        try {
            walk()
            Log.i(TAG, "$name: done")
        } catch (e: Exception) {
            // said, and the walk goes on from Home: what was reached is still recorded
            Log.w(TAG, "$name: not reached: ${e.message}")
            repeat(4) { device.pressBack() }
            if (device.wait(Until.hasObject(By.pkg(app)), 2_000) != true) startActivityAndWait()
        }
    }

    private fun MacrobenchmarkScope.home() {
        tapNav("Home")
        device.waitForIdle()
        scrollDown()
    }

    private fun MacrobenchmarkScope.browse() {
        tapNav("Browse")
        need(By.text(series))
        scrollDown()
    }

    private fun MacrobenchmarkScope.read(seriesName: String, book: String, pages: Int) {
        tapNav("Browse")
        reveal(By.text(seriesName)).click()
        // the last one: a book can be called what its series is, whose name heads the page
        val bookCard = By.text(Pattern.compile("^" + Pattern.quote(book) + ".*"))
        reveal(bookCard)
        device.findObjects(bookCard).last().click()
        need(By.text(Pattern.compile("^(Start|Continue|Read|Read again|Start reading|Read #.*)$"))).click()
        device.wait(Until.gone(By.text(book)), WAIT)
        Thread.sleep(3_000)    // the first page loads
        val w = device.displayWidth
        val h = device.displayHeight
        repeat(pages) {
            device.swipe(w * 8 / 10, h / 2, w * 2 / 10, h / 2, 20)
            device.waitForIdle()
            Thread.sleep(700)
        }
        device.pressBack()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** A button of the bottom bar (or the side bar): the last one of that name on the screen. */
    private fun MacrobenchmarkScope.tapNav(label: String) {
        need(By.text(label))
        device.findObjects(By.text(label)).last().click()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.need(selector: BySelector): UiObject2 =
        device.wait(Until.findObject(selector), WAIT) ?: error("not on the screen: $selector")

    /** Scrolls the page until it shows, a few times at most: down, then up, as the page stays where the last part left it. */
    private fun MacrobenchmarkScope.reveal(selector: BySelector): UiObject2 {
        device.wait(Until.findObject(selector), 5_000)?.let { return it }
        for (direction in listOf(Direction.DOWN, Direction.UP)) repeat(6) {
            scroll(direction)
            device.findObject(selector)?.let { return it }
        }
        error("not found by scrolling: $selector")
    }

    private fun MacrobenchmarkScope.scrollDown() = scroll(Direction.DOWN)

    private fun MacrobenchmarkScope.scroll(direction: Direction) {
        // the page itself: on a narrow screen the row of tabs above it scrolls too, sideways
        val list = device.findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.height() }
        val x = device.displayWidth / 2
        val h = device.displayHeight
        val (from, to) = if (direction == Direction.DOWN) h * 3 / 4 to h / 4 else h / 4 to h * 3 / 4
        if (list != null) list.scroll(direction, 0.8f) else device.swipe(x, from, x, to, 20)
        device.waitForIdle()
    }
}
