// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.epub

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_epub_reader_type_komga_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_epub_reader_type_ttsu_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_epub_reader_type_ttsu_github
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_epub_ttsu_github_desc
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.EpubReaderType
import snd.komelia.settings.model.EpubReaderType.KOMGA_EPUB
import snd.komelia.settings.model.EpubReaderType.TTSU_EPUB
import snd.komelia.ui.settings.hub.HubChoiceRow
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubRow
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.ui.strings.AppStrings

/** fork: the two EPUB readers as choices in a card group (was a drop-down), each with what it does. */
@Composable
fun EpubReaderSettingsContent(
    readerType: EpubReaderType,
    onReaderChange: (EpubReaderType) -> Unit,
) {
    HubGroup {
        EpubReaderType.entries.forEachIndexed { index, type ->
            if (index > 0) RowDivider()
            HubChoiceRow(
                title = stringResource(AppStrings.forEpubReaderType(type)),
                description = stringResource(
                    when (type) {
                        TTSU_EPUB -> Res.string.settings_epub_reader_type_ttsu_desc
                        KOMGA_EPUB -> Res.string.settings_epub_reader_type_komga_desc
                    }
                ),
                selected = readerType == type,
                onClick = { onReaderChange(type) },
            )
        }
        if (readerType == TTSU_EPUB) {
            val uriHandler = LocalUriHandler.current
            RowDivider()
            HubRow(
                title = stringResource(Res.string.settings_epub_reader_type_ttsu_github),
                description = stringResource(Res.string.settings_epub_ttsu_github_desc),
                onClick = { uriHandler.openUri("https://github.com/ttu-ttu/ebook-reader") },
            )
        }
    }
}
