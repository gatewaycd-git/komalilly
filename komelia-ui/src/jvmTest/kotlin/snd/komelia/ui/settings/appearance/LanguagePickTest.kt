// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.ui.AppLanguage
import snd.komelia.ui.LanguageChoice
import snd.komelia.ui.LocalLanguageChanges
import snd.komelia.ui.LocalLanguageChoice
import snd.komelia.ui.LocalNotifications
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Settings > Appearance: the language of the app, once there is more than one. */
@OptIn(ExperimentalTestApi::class)
class LanguagePickTest {
    private val english = AppLanguage("en", "English")
    private val german = AppLanguage("de", "Deutsch")

    private class Choice(private val canBeKept: Boolean = true) : LanguageChoice {
        override val changes = MutableStateFlow(0)
        private var tag: String? = null
        override fun chosen() = tag
        override fun choose(tag: String?): Boolean {
            this.tag = tag
            changes.value++
            return canBeKept
        }
    }

    private fun pick(
        languages: List<AppLanguage>,
        choice: Choice,
        notifications: AppNotifications = AppNotifications(),
        look: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(700, 300) {
        setContent {
            CompositionLocalProvider(
                LocalLanguageChoice provides choice,
                LocalLanguageChanges provides choice.changes.collectAsState().value,
                LocalNotifications provides notifications,
            ) { LanguagePick(languages) }
        }
        look()
    }

    @Test
    fun `with one language there is nothing to choose`() = pick(listOf(english), Choice()) {
        onNodeWithText("Language").assertDoesNotExist()
        onNodeWithText("English").assertDoesNotExist()
    }

    @Test
    fun `the device's language is used until another is chosen, and can be again`() {
        val choice = Choice()
        pick(listOf(english, german), choice) {
            onNodeWithText("Same as this device").assertIsSelected()
            onNodeWithText("Deutsch").performClick()
            onNodeWithText("Deutsch").assertIsSelected()
            onNodeWithText("Same as this device").assertIsNotSelected()
            assertEquals("de", choice.chosen())
            onNodeWithText("Same as this device").performClick()
            onNodeWithText("Same as this device").assertIsSelected()
            assertEquals(null, choice.chosen())
        }
    }

    @Test
    fun `a language that can't be kept is said`() {
        val notifications = AppNotifications()
        pick(listOf(english, german), Choice(canBeKept = false), notifications) {
            onNodeWithText("Deutsch").performClick()
            waitUntil { notifications.shown().isNotEmpty() }
            val said = assertIs<AppNotification.Error>(notifications.shown().single())
            assertTrue("couldn’t be saved" in said.message, said.message)
        }
    }

    private fun AppNotifications.shown() = runBlocking { getNotifications().first().toList() }
}
