// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_language
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_language_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_language_not_kept
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotification
import snd.komelia.ui.APP_LANGUAGES
import snd.komelia.ui.AppLanguage
import snd.komelia.ui.LocalLanguageChanges
import snd.komelia.ui.LocalLanguageChoice
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.platform.cursorForHand

/** The language of the app: the device's, or one of [languages]. Nothing while there is only one. */
@Composable
internal fun LanguagePick(languages: List<AppLanguage> = APP_LANGUAGES) {
    val choice = LocalLanguageChoice.current ?: return
    if (languages.size < 2) return
    // read, so that this is composed again after a change
    LocalLanguageChanges.current
    val chosen = choice.chosen()
    val notifications = LocalNotifications.current
    val scope = rememberCoroutineScope()

    fun pick(tag: String?) {
        if (choice.choose(tag)) return
        scope.launch { notifications.add(AppNotification.Error(getString(Res.string.appearance_language_not_kept))) }
    }

    val sameAsDevice = SteadyItem {
        LanguageChip(stringResource(Res.string.appearance_language_device), chosen == null) { pick(null) }
    }
    StylePick(
        stringResource(Res.string.appearance_language),
        listOf(sameAsDevice) + languages.map { language ->
            SteadyItem { LanguageChip(language.ownName, chosen == language.tag) { pick(language.tag) } }
        },
    )
    RowDivider()
}

@Composable
private fun LanguageChip(name: String, isSelected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { ChipText(name) },
        modifier = Modifier.cursorForHand(),
    )
}
