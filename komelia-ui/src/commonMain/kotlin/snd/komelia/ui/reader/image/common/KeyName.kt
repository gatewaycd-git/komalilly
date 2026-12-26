// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_alt
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_ctrl
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_end
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_enter
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_esc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_home
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_shift
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.key_space
import org.jetbrains.compose.resources.stringResource

/** What is printed on a key: "Ctrl" is "Strg" on a German keyboard. Letters, arrows and F11 are the same on all. */
@Composable
internal fun keyName(key: String): String = when (key) {
    "Home" -> stringResource(Res.string.key_home)
    "End" -> stringResource(Res.string.key_end)
    "Shift" -> stringResource(Res.string.key_shift)
    "Ctrl" -> stringResource(Res.string.key_ctrl)
    "Alt" -> stringResource(Res.string.key_alt)
    "Esc" -> stringResource(Res.string.key_esc)
    "Enter" -> stringResource(Res.string.key_enter)
    "Space" -> stringResource(Res.string.key_space)
    else -> key
}
