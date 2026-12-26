// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.ui.text.intl.Locale

/** The language the app is shown in ("pt-BR"), for the parts that don't read the strings file: the EPUB pages. */
fun appLanguage(): String = Locale.current.toLanguageTag()
