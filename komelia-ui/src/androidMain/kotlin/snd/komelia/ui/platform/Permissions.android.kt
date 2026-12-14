// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger { }

/** fork: looked at again when the app is back in front: it can be allowed in Android's settings meanwhile. */
@Composable
actual fun hasLanPermission(): Boolean {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(isLanAllowed(context)) }
    LifecycleResumeEffect(context) {
        allowed = isLanAllowed(context)
        onPauseOrDispose { }
    }
    return allowed
}

private fun isLanAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

@Composable
actual fun rememberOpenAppSettings(): () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        {
            val app = Uri.fromParts("package", context.packageName, null)
            val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
            try {
                context.startActivity(page)
            } catch (e: ActivityNotFoundException) {
                logger.warn(e) { "This device has no settings page for the app" }
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
    }
}
