// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.offline.downloads.WifiOnlyNotice")

/**
 * ACCESS_NETWORK_STATE is declared in the app's manifest (this library module has none of its own, so lint can't
 * see it). Should it ever be missing, the check says "not metered" rather than crash: downloads aren't held back
 * by a question the app can't answer.
 */
@SuppressLint("MissingPermission")
@Composable
actual fun rememberMeteredNetworkCheck(): () -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        {
            try {
                context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
            } catch (e: SecurityException) {
                logger.warn(e) { "Can't tell whether the network is metered (no permission); taking it as not metered" }
                false
            }
        }
    }
}
