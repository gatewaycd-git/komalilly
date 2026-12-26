// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.hub

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import snd.komelia.ui.LanguageChoice
import snd.komelia.homefilters.HomeScreenFilterRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.home.edit.getDefaultFilters

/**
 * "Reset all to system defaults": every setting as on a new install, Home's rows included. Accounts, servers,
 * libraries, downloads and where they're stored, reading progress, keys and per-book colour corrections stay.
 */
class SettingsReset(
    private val settings: CommonSettingsRepository,
    private val imageReader: ImageReaderSettingsRepository,
    private val epubReader: EpubReaderSettingsRepository,
    private val homeFilters: HomeScreenFilterRepository,
    private val offline: OfflineSettingsRepository?,
    private val language: LanguageChoice? = null,
) {
    suspend fun resetAll() {
        settings.resetToDefaults()
        imageReader.resetToDefaults()
        epubReader.resetToDefaults()
        offline?.resetToDefaults()
        homeFilters.putFilters(getDefaultFilters())
        language?.choose(null)
    }
}
