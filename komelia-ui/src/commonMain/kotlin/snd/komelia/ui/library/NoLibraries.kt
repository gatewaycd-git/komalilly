// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_all_hidden
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_all_hidden_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_choose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_set_up
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_libraries_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.heartbeat.LocalServerAvailability

/** Why Home and Browse have no library to show. */
enum class NoLibraries {
    /** There is none: the last one was removed, or its server signed out of. */
    NONE,

    /** Every one is switched off in Settings > Accounts & libraries. */
    ALL_HIDDEN,
}

/**
 * [shown]: how many libraries the app shows; [known]: with those switched off. null: there is one to show, or that
 * can't be told, as a server isn't answering ([waiting]).
 */
internal fun noLibraries(shown: Int, known: Int, waiting: Boolean): NoLibraries? = when {
    shown > 0 -> null
    known > 0 -> NoLibraries.ALL_HIDDEN
    waiting -> null
    else -> NoLibraries.NONE
}

@Composable
fun noLibraries(): NoLibraries? {
    val state = LocalKomgaState.current
    return noLibraries(
        shown = state.libraries.collectAsState().value.size,
        known = state.allLibraries.collectAsState().value.size,
        waiting = LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false,
    )
}

/** Opens Settings > Accounts & libraries, where libraries are added; provided by MainScreen. */
val LocalOpenLibrarySetup = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Home and Browse without a library: they say so, with a button to where one is set up (the user, 22 Dec: removing
 * the last one led to the sign-in page, and then to an empty Home).
 */
@Composable
fun NoLibrariesContent(why: NoLibraries, modifier: Modifier = Modifier) {
    val openSetup = LocalOpenLibrarySetup.current
    val hidden = why == NoLibraries.ALL_HIDDEN
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            // scrolls: a phone on its side, or large text
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 420.dp),
        ) {
            Text(
                stringResource(if (hidden) Res.string.no_libraries_all_hidden_title else Res.string.no_libraries_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(if (hidden) Res.string.no_libraries_all_hidden else Res.string.no_libraries_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (openSetup != null) Button(onClick = openSetup) {
                Text(stringResource(if (hidden) Res.string.no_libraries_choose else Res.string.no_libraries_set_up))
            }
        }
    }
}
