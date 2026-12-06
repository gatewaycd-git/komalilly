// Changed in this fork: the location in plain words (the app's own storage said as such; a picked folder as
// "Internal storage › Documents › …", as on the local library cards).
package snd.komelia.ui.settings.offline.downloads

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_storage_app_own
import io.github.vinceglb.filekit.AndroidFile
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalFolderAccess
import io.github.vinceglb.filekit.PlatformFile
import java.io.File
import kotlin.io.path.absolute

@Composable
internal actual fun rememberStorageLabel(file: PlatformFile): String {
    val context = LocalContext.current
    val appOwn = stringResource(Res.string.settings_offline_storage_app_own)
    return remember(file, appOwn) {
        when (val androidFile = file.androidFile) {
            is AndroidFile.FileWrapper -> labelForFile(context, androidFile.file, appOwn)
            is AndroidFile.UriWrapper -> labelForUri(androidFile.uri)
        }
    }
}

private fun labelForFile(context: Context, file: File, appOwn: String): String {
    val internalDir = context.filesDir.toPath().absolute()
    val currentPath = file.toPath().absolute()
    return if (currentPath.startsWith(internalDir)) appOwn else currentPath.toString()
}

private const val AUTHORITY_DOCUMENT_EXTERNAL_STORAGE = "com.android.externalstorage.documents"

private fun labelForUri(uri: Uri): String = when {
    uri.authority == AUTHORITY_DOCUMENT_EXTERNAL_STORAGE && DocumentsContract.isTreeUri(uri) ->
        // fork: "Internal storage › Documents › Komalilly" (was the raw "primary:Documents/Komalilly")
        runCatching { LocalFolderAccess().displayPath(uri.toString()) }.getOrNull() ?: uri.lastPathSegment ?: "$uri"

    else -> uri.path ?: uri.toString()
}
