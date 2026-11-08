package snd.komelia.ui.reader

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_loading_local_copy
import org.jetbrains.compose.resources.stringResource

/** Shown on reader loading screens when book content is read from a downloaded copy. */
@Composable
fun LocalCopyIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Filled.Home,
        contentDescription = stringResource(Res.string.reader_loading_local_copy),
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = modifier.size(28.dp),
    )
}
