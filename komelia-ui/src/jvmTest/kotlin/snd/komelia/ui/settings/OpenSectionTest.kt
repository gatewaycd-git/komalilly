// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.isActive
import kotlin.test.Test
import kotlin.test.assertTrue

private var lastModel: SectionModel? = null

private class SectionModel : ScreenModel

private class FirstSection : Screen {
    @Composable
    override fun Content() {
        lastModel = rememberScreenModel { SectionModel() }
        Text("First section")
    }
}

private class SecondSection : Screen {
    @Composable
    override fun Content() {
        lastModel = rememberScreenModel { SectionModel() }
        Text("Second section")
    }
}

/** Clicking about in Settings on desktop: "Key ...:transition was used multiple times" crashed the app. */
@OptIn(ExperimentalTestApi::class)
class OpenSectionTest {
    private fun clicking(vararg sections: () -> Screen, shown: String) = runComposeUiTest {
        mainClock.autoAdvance = false
        lateinit var navigator: Navigator
        setContent {
            Navigator(FirstSection(), onBackPressed = null) {
                navigator = it
                Column { CurrentScreen() }
            }
        }
        mainClock.advanceTimeByFrame()
        for (section in sections) {
            runOnIdle { navigator.openSection(section()) }
            mainClock.advanceTimeByFrame()
        }
        mainClock.advanceTimeBy(1000)
        onNodeWithText(shown).assertExists()
        // still working: not the one that was closed along the way
        assertTrue(lastModel!!.screenModelScope.isActive, "the page's model was closed")
    }

    @Test
    fun `the open section clicked again`() = clicking({ FirstSection() }, { FirstSection() }, shown = "First section")

    @Test
    fun `there and straight back`() = clicking({ SecondSection() }, { FirstSection() }, shown = "First section")

    @Test
    fun `back and forth quickly`() =
        clicking({ SecondSection() }, { FirstSection() }, { SecondSection() }, shown = "Second section")
}
