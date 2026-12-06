// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.json.Json
import snd.komelia.settings.model.ThemeSettings

/**
 * A copy of the theme settings kept where it can be read the moment the app starts. The settings themselves live in
 * the database, which takes a moment to open, and until then the first screen used the default theme: a flash of
 * the Komalilly green before your own theme. Written every time the theme settings are read or changed.
 */
class StartupThemeCache(context: Context) {
    private val preferences = context.getSharedPreferences("komalilly-startup-theme", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): ThemeSettings? {
        val saved = preferences.getString(KEY, null) ?: return null
        // a copy from an older version that no longer reads: the default theme for a moment, as before
        return runCatching { json.decodeFromString<ThemeSettings>(saved) }.getOrNull()
    }

    fun write(settings: ThemeSettings) {
        val encoded = json.encodeToString(settings)
        if (preferences.getString(KEY, null) != encoded) preferences.edit { putString(KEY, encoded) }
    }

    private companion object {
        const val KEY = "theme"
    }
}
