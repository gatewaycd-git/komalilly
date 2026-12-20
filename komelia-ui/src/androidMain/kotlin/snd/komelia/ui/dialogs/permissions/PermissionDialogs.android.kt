// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.permissions

import android.provider.DocumentsContract
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import io.github.vinceglb.filekit.PlatformFile

@Composable
actual fun DownloadNotificationRequestDialog(onComplete: (granted: Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionRequester = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { granted -> onComplete(granted) }
        )
        LaunchedEffect(Unit) {
            permissionRequester.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    } else {
        LaunchedEffect(Unit) { onComplete(true) }
    }
}

/**
 * fork: older Androids' picker (seen on 8) opens on an empty "Recent" and hides the device's storage behind its menu
 * unless asked for it, the way the system's own file app asks.
 */
private class OpenFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input).putExtra("android.content.extra.SHOW_ADVANCED", true)
}

@Composable
actual fun StoragePermissionRequestDialog(
    startInDocuments: Boolean,
    startAt: String?,
    onComplete: (directory: PlatformFile?) -> Unit,
) {
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(contract = OpenFolder()) { uri ->
        // fork: always report back, also when the picker is cancelled - otherwise the caller keeps waiting and
        // "Change location" stops responding (the picker's top level can't be used, so cancelling is common)
        if (uri == null) {
            onComplete(null)
            return@rememberLauncherForActivityResult
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val granted = runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }.isSuccess
        onComplete(if (granted) PlatformFile(uri) else null)
    }
    LaunchedEffect(Unit) {
        // fork: start in Documents; Android doesn't let apps use the top level of storage, Download or Android
        val documents = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")
        val start = startAt?.let(::folderToOpenAt) ?: if (startInDocuments) documents else null
        runCatching { launcher.launch(start) }.onFailure { onComplete(null) }
    }
}

/**
 * fork (19 Dec): the picker's starting place for a folder key: a picked folder (a tree) as its own document, a folder
 * inside one as it is; null when it isn't one of the system's folders.
 */
private fun folderToOpenAt(key: String): Uri? = runCatching {
    val uri = Uri.parse(key)
    if (uri.pathSegments.size == 2 && uri.pathSegments[0] == "tree") {
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else uri.takeIf { it.scheme == "content" }
}.getOrNull()

@Composable
actual fun AccessLocalNetworkRequestDialog(onComplete: (granted: Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
        val permissionRequester = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { granted -> onComplete(granted) }
        )
        LaunchedEffect(Unit) {
            permissionRequester.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    } else {
        LaunchedEffect(Unit) { onComplete(true) }
    }
}