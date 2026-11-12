// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberMeteredNetworkCheck(): () -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false }
    }
}
