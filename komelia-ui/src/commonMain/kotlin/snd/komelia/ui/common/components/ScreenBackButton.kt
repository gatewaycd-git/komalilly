// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.platform.PlatformType.MOBILE
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_back
import org.jetbrains.compose.resources.stringResource

/**
 * Back arrow for series/book pages on mobile, where there's no top app bar with one. Returns to the page
 * you came from (Browse, Home or Search); that page keeps its scroll position because it stays in the
 * navigator's back stack. Desktop and web already show a back arrow in the app bar.
 */
@Composable
fun ScreenBackButton() {
    if (LocalPlatform.current != MOBILE) return
    val navigator = LocalNavigator.currentOrThrow
    if (!navigator.canPop) return
    IconButton(onClick = { navigator.pop() }) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.button_back))
    }
}
