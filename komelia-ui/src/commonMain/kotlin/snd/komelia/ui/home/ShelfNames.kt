// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_keep_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_on_deck
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_recently_added_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_recently_added_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_recently_read_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_recently_realeased_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_default_recently_updated_series
import org.jetbrains.compose.resources.stringResource

/**
 * The names Home's own shelves are stored under, in every language: which language the app is in can change. A shelf
 * the user named keeps that name.
 */
internal object ShelfNames {
    const val KEEP_READING = "Keep reading"
    const val ON_DECK = "On deck"
    const val RELEASED = "Recently released books"
    const val ADDED_BOOKS = "Recently added books"
    const val ADDED_SERIES = "Recently added series"
    const val UPDATED_SERIES = "Recently updated series"
    const val READ_BOOKS = "Recently read books"
}

/** The name of a shelf as it is shown, for the name it is [stored] under. */
@Composable
internal fun shelfName(stored: String): String = when (stored) {
    ShelfNames.KEEP_READING -> stringResource(Res.string.home_filter_default_keep_reading)
    ShelfNames.ON_DECK -> stringResource(Res.string.home_filter_default_on_deck)
    ShelfNames.RELEASED -> stringResource(Res.string.home_filter_default_recently_realeased_books)
    ShelfNames.ADDED_BOOKS -> stringResource(Res.string.home_filter_default_recently_added_books)
    ShelfNames.ADDED_SERIES -> stringResource(Res.string.home_filter_default_recently_added_series)
    ShelfNames.UPDATED_SERIES -> stringResource(Res.string.home_filter_default_recently_updated_series)
    ShelfNames.READ_BOOKS -> stringResource(Res.string.home_filter_default_recently_read_books)
    else -> stored
}
