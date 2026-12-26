// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.ui.LanguageChoice

private const val FILE = "language"
private const val TAG = "tag"

/**
 * The language chosen in the app. From Android 13 on the system keeps it, and its own page for the app's language
 * shows the same one. Before, it is kept here: AppCompat opens the screen again in it (see the manifest), but the texts
 * go by the languages of the whole process, which [use] sets.
 */
class AndroidLanguageChoice(private val context: Context) : LanguageChoice {
    override val changes: StateFlow<Int> = MutableStateFlow(0)

    override fun chosen(): String? =
        if (isKeptHere) kept(context) else AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag()

    override fun choose(tag: String?): Boolean {
        val isKept = !isKeptHere || file(context).edit().putString(TAG, tag).commit()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag.orEmpty()))
        return isKept
    }

    companion object {
        private val isKeptHere = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

        private fun file(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        private fun kept(context: Context) = file(context).getString(TAG, null)

        /**
         * Before Android 13: at the start, for what is done without a screen; for each screen, before it shows
         * anything; and after the device's settings changed, which sets its own languages again.
         */
        fun use(context: Context) {
            if (!isKeptHere) return
            val chosen = kept(context)?.let(LocaleList::forLanguageTags)?.takeIf { !it.isEmpty }
            val languages = chosen ?: Resources.getSystem().configuration.locales
            // an empty list isn't accepted: the texts then stay in the language they are in
            if (!languages.isEmpty) LocaleList.setDefault(languages)
        }
    }
}
