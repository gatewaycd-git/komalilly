// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

package snd.komelia.ui.settings.hub

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import snd.komelia.ui.settings.accounts.AccountsLibrariesScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.ui.graphics.vector.ImageVector
import cafe.adriel.voyager.core.screen.Screen
import org.jetbrains.compose.resources.StringResource
import snd.komelia.ui.settings.appearance.AppSettingsScreen

/** The sections of the reorganised Settings, in order. */
enum class SettingsSection(val icon: ImageVector, val title: StringResource) {
    APPEARANCE(Icons.Default.Palette, Res.string.settings_navigation_appearance),
    LIBRARY(Icons.Default.GridView, Res.string.settings_section_library),
    READING(Icons.AutoMirrored.Filled.MenuBook, Res.string.settings_section_reading),
    OFFLINE(Icons.Default.Download, Res.string.settings_section_offline),
    // fork: looking up series details online (desktop and Android)
    FIND_DETAILS(Icons.Default.ManageSearch, Res.string.find_details_title),
    // fork: Account and Local libraries in one (Accounts & libraries); the Account page is a button on the Komga card
    ACCOUNT(Icons.Default.Person, Res.string.accounts_libraries_title),
    SERVER(Icons.Default.Dns, Res.string.settings_section_server),
    ADVANCED(Icons.Default.Science, Res.string.settings_section_advanced);

    fun screen(): Screen = when (this) {
        APPEARANCE -> AppSettingsScreen()
        LIBRARY -> LibrarySettingsScreen()
        READING -> ReadingSettingsScreen()
        OFFLINE -> DownloadsOfflineSettingsScreen()
        FIND_DETAILS -> snd.komelia.ui.settings.finddetails.FindDetailsSettingsScreen()
        ACCOUNT -> AccountsLibrariesScreen()
        SERVER -> ServerHubScreen()
        ADVANCED -> AdvancedSettingsScreen()
    }
}
