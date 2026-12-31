// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.ui.heartbeat.ServerMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Where the bud sits in a title row (the user, 10 Dec): at the right end, the same distance from the edge whatever
 * else is in the row; a long title stops short of what is at the end; a second row's end lines up under the end and
 * the bud.
 */
@OptIn(ExperimentalTestApi::class)
class BudTitleRowTest {
    private val status = BudStatus(
        marks = MutableStateFlow(emptyList<ServerMark>()),
        showingDownloads = MutableStateFlow(false),
        canGoOffline = MutableStateFlow(false),
        tryNow = {},
        signIn = {},
        goOffline = {},
    )

    private fun ComposeUiTest.row(title: String, withEnd: Boolean, second: Boolean = false) = setContent {
        CompositionLocalProvider(LocalBudStatus provides status) {
            BudTitleRow(
                Modifier.width(400.dp),
                endInset = 16.dp,
                end = { if (withEnd) Text("Menu", Modifier.width(60.dp).testTag("end")) },
                secondEnd = if (second) {
                    { Text("Customize", Modifier.weight(1f).testTag("second")) }
                } else null,
            ) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("title"))
            }
        }
    }

    private fun ComposeUiTest.bud() =
        onNodeWithContentDescription("What's happening").getBoundsInRoot()

    private fun ComposeUiTest.bounds(tag: String) = onNodeWithTag(tag).getBoundsInRoot()

    @Test
    fun `without an app status and with nothing under way the row still shows, without a bud`() = runComposeUiTest {
        // the bud draws nothing then; the row took it as always there and stopped the desktop app (16 Dec)
        setContent {
            BudTitleRow(Modifier.width(400.dp), endInset = 16.dp, end = { Text("Menu", Modifier.testTag("end")) }) {
                Text("Sign in", modifier = Modifier.testTag("title"))
            }
        }
        onNodeWithTag("title").assertExists()
        assertEquals(384f, bounds("end").right.value, 0.5f)
    }

    @Test
    fun `under a top bar with the bud a page that refreshes shows none, and the bar's breathes`() = runComposeUiTest {
        // on a computer one came up beside Customize whenever Home refreshed (the user, 29 Dec)
        val work = PagesWork()
        val refreshing = mutableStateOf(true)
        setContent {
            CompositionLocalProvider(LocalPagesWork provides work) {
                BudTitleRow(
                    Modifier.width(400.dp),
                    endInset = 16.dp,
                    refreshing = refreshing.value,
                    refreshingDescription = "Refreshing",
                    end = { Text("Customize", Modifier.testTag("end")) },
                ) { Text("Home") }
            }
        }
        mainClock.advanceTimeBy(5_000)
        onNodeWithContentDescription("Refreshing").assertDoesNotExist()
        assertEquals(384f, bounds("end").right.value, 0.5f)
        assertTrue(work.isUnderWay)
        refreshing.value = false
        waitForIdle()
        assertFalse(work.isUnderWay)
    }

    @Test
    fun `the bud is at the right end, the same with or without a menu`() = runComposeUiTest {
        row("Home", withEnd = false)
        assertEquals(384f, bud().right.value, 0.5f)
    }

    @Test
    fun `with a menu the bud stays at the end and the menu comes before it`() = runComposeUiTest {
        row("Home", withEnd = true)
        assertEquals(384f, bud().right.value, 0.5f)
        assertTrue(bounds("end").right <= bud().left, "the menu is before the bud")
    }

    @Test
    fun `a long title stops short of what is at the end`() = runComposeUiTest {
        row("Accounts and libraries on this device, and a good deal more besides", withEnd = true)
        assertTrue(bounds("title").right < bounds("end").left, "the title stops before the menu")
    }

    @Test
    fun `with wide chips the second row's end keeps its width, under the bud`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalBudStatus provides status) {
                BudTitleRow(
                    Modifier.width(400.dp),
                    endInset = 16.dp,
                    end = { Text("Menu", Modifier.width(200.dp).testTag("end")) },
                    secondStart = { Text("chips", Modifier.width(250.dp).testTag("chips")) },
                    secondEnd = { Text("Customize", Modifier.weight(1f).testTag("second")) },
                ) { Text("Home") }
            }
        }
        val chips = bounds("chips")
        val second = bounds("second")
        assertEquals(250f, (chips.right - chips.left).value, 0.5f, "the chips keep their width")
        assertEquals(bud().right.value, second.right.value, 0.5f, "right edges line up")
        assertTrue(chips.right < second.left, "side by side")
    }

    @Test
    fun `where a second row's end does not fit its short form is in the same place`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalBudStatus provides status) {
                BudTitleRow(
                    Modifier.width(400.dp),
                    endInset = 16.dp,
                    end = { Text("Menu", Modifier.testTag("end")) },
                    secondStart = { Text("chips", Modifier.width(300.dp).testTag("chips")) },
                    secondEnd = { Text("Customize", Modifier.width(150.dp).testTag("second")) },
                    secondEndShort = { Text("C", Modifier.width(40.dp).testTag("short")) },
                ) { Text("Home") }
            }
        }
        val chips = bounds("chips")
        val short = bounds("short")
        assertEquals(300f, (chips.right - chips.left).value, 0.5f, "the chips keep their width")
        assertTrue(short.top < chips.bottom && chips.top < short.bottom, "one row")
        assertTrue(chips.right < short.left, "side by side")
        assertEquals(bud().right.value, short.right.value, 0.5f, "right edges line up")
        onNodeWithTag("second").assertIsNotDisplayed()
    }

    @Test
    fun `a second row's end spans the first row's end and the bud`() = runComposeUiTest {
        row("Home", withEnd = true, second = true)
        val second = bounds("second")
        assertEquals(bounds("end").left.value, second.left.value, 0.5f)
        assertEquals(bud().right.value, second.right.value, 0.5f)
    }

    @Test
    fun `under a short library name the second row's end is still as wide as its text`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalBudStatus provides status) {
                BudTitleRow(
                    Modifier.width(400.dp),
                    endInset = 16.dp,
                    end = { Text("Iris", Modifier.width(30.dp).testTag("end")) },
                    secondStart = { Text("chips", Modifier.width(100.dp).testTag("chips")) },
                    secondEnd = { SortFilterButton(false, {}, Modifier.weight(1f).testTag("second"), "Customize") },
                ) { SortFilterButton(false, {}, Modifier.testTag("free"), "Customize") }
            }
        }
        val free = bounds("free")
        val second = bounds("second")
        assertEquals((free.right - free.left).value, (second.right - second.left).value, 0.5f, "its own width")
        assertEquals((free.bottom - free.top).value, (second.bottom - second.top).value, 0.5f, "on one line")
        assertEquals(bud().right.value, second.right.value, 0.5f, "right edges line up")
    }
}
