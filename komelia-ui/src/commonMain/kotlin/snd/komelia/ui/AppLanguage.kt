// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.intl.Locale
import kotlinx.coroutines.flow.StateFlow

/** The language the app is shown in ("pt-BR"), for the parts that don't read the strings file: the EPUB pages. */
fun appLanguage(): String = Locale.current.toLanguageTag()

/** A language the app can be shown in: its [tag], as in "pt-BR", and what it calls itself ("Português"). */
data class AppLanguage(val tag: String, val ownName: String)

/**
 * The languages with all texts translated, English first: only complete ones are in the app (LanguagesTest looks).
 * While there is only one, Settings > Appearance has no choice of language. How to add one: translations/README.md.
 */
val APP_LANGUAGES = listOf(AppLanguage("en", "English"))

/** The language chosen in the app, kept apart from the settings: it is needed before they can be read. */
interface LanguageChoice {
    /** Goes up when the language changes while the windows stay open (on the computer; Android opens them again). */
    val changes: StateFlow<Int>

    /** The tag of the language chosen, null for the device's. Android has a page of its own for it: ask each time. */
    fun chosen(): String?

    /** Shows the app in [tag]'s language (null: the device's); false when it couldn't be kept for the next start. */
    fun choose(tag: String?): Boolean
}

/** Null where the language can't be chosen (the web app). */
val LocalLanguageChoice = staticCompositionLocalOf<LanguageChoice?> { null }

/** Static: when it changes, everything below it is composed again, and so reads its texts in the new language. */
val LocalLanguageChanges = staticCompositionLocalOf { 0 }
