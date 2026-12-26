// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.ui.LanguageChoice

private const val FILE = "language"
private const val TAG = "tag"

/**
 * The language chosen in the app. From Android 13 on the system keeps it, and its own page for the app's language
 * shows the same one; before, AppCompat does (see the manifest). Either way the screen is opened again with it.
 */
class AndroidLanguageChoice(private val context: Context) : LanguageChoice {
    override val changes: StateFlow<Int> = MutableStateFlow(0)

    override fun chosen(): String? = AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag()

    override fun choose(tag: String?): Boolean {
        if (isKeptByTheApp) context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(TAG, tag) }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag.orEmpty()))
        return true
    }

    companion object {
        private val isKeptByTheApp = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

        /** Before Android 13 only a screen brings the language along: a download in the background has none. */
        fun useWithoutAScreen(context: Context) {
            if (!isKeptByTheApp) return
            val tag = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(TAG, null) ?: return
            LocaleList.setDefault(LocaleList.forLanguageTags(tag))
        }
    }
}
