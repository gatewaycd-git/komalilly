// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.ui.LanguageChoice
import java.util.WeakHashMap

private const val FILE = "language"
private const val TAG = "tag"

/**
 * The language chosen in the app. From Android 13 on the system keeps it, and its own page for the app's language
 * shows the same one. Before, it is kept here and each screen opens in it: AppCompat, which can do this too, hands the
 * languages to the system, and that put English first again.
 */
class AndroidLanguageChoice(private val context: Context) : LanguageChoice {
    override val changes: StateFlow<Int> = MutableStateFlow(0)

    override fun chosen(): String? =
        if (isKeptHere) kept(context) else AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag()

    override fun choose(tag: String?): Boolean {
        if (!isKeptHere) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag.orEmpty()))
            return true
        }
        val isKept = file(context).edit().putString(TAG, tag).commit()
        use(context)
        screens.keys.toList().forEach(Activity::recreate)
        return isKept
    }

    companion object {
        private val isKeptHere = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

        /** Those that are open, on top or not. */
        private val screens = WeakHashMap<Activity, Unit>()

        private fun file(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        private fun kept(context: Context) = file(context).getString(TAG, null)
        private fun languages(context: Context) =
            kept(context)?.let(LocaleList::forLanguageTags)?.takeIf { !it.isEmpty }

        /** For what is done without a screen too; again after the device's settings changed, which sets its own. */
        fun use(context: Context) {
            if (!isKeptHere) return
            val languages = languages(context) ?: Resources.getSystem().configuration.locales
            // an empty list isn't accepted: the texts then stay in the language they are in
            if (!languages.isEmpty) LocaleList.setDefault(languages)
        }

        /** What a screen is made of, in the language chosen: the direction of writing, and the system's own texts. */
        fun inLanguage(base: Context): Context {
            val languages = (if (isKeptHere) languages(base) else null) ?: return base
            return base.createConfigurationContext(Configuration().apply { setLocales(languages) })
        }

        fun opened(screen: Activity) {
            if (!isKeptHere) return
            screens[screen] = Unit
            use(screen)
        }

        fun closed(screen: Activity) {
            screens.remove(screen)
        }

        /** The device has moved on to Android 13 since: what was kept here goes to the system, once. */
        fun handOver(context: Context) {
            val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) kept(context) ?: return else return
            context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tag)
            file(context).edit().remove(TAG).apply()
        }
    }
}
