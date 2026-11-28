// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.imagereader

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_clear_cache
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_clear_cache_button
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_clear_cache_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_preload_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_preload_downloaded_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_slider_previews
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_slider_previews_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_controls_double_tap
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_controls_double_tap_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_swipe_pages
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_swipe_pages_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_volume_key_navigation
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_volume_key_navigation_desc
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.settings.hub.HubActionRow
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubSwitchRow
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.ui.settings.imagereader.onnxruntime.OnnxRuntimeSettingsContent
import snd.komelia.ui.settings.imagereader.onnxruntime.OnnxRuntimeSettingsState
import snd.komelia.ui.settings.imagereader.onnxruntime.isOnnxRuntimeSupported

@Composable
fun ImageReaderSettingsContent(
    loadThumbnailPreviews: Boolean,
    onLoadThumbnailPreviewsChange: (Boolean) -> Unit,

    volumeKeysNavigation: Boolean,
    onVolumeKeysNavigationChange: (Boolean) -> Unit,
    preloadDownloaded: Boolean,
    onPreloadDownloadedChange: (Boolean) -> Unit,
    swipeToTurnPages: Boolean = true,
    onSwipeToTurnPagesChange: (Boolean) -> Unit = {},
    controlsByDoubleTap: Boolean = false,
    onControlsByDoubleTapChange: (Boolean) -> Unit = {},

    onCacheClear: () -> Unit,
    onnxRuntimeSettingsState: OnnxRuntimeSettingsState,
) {
    // fork: the card-group style of the other settings pages
    val platform = LocalPlatform.current
    HubGroup {
        HubSwitchRow(
            stringResource(Res.string.settings_image_slider_previews),
            stringResource(Res.string.settings_image_slider_previews_desc),
            loadThumbnailPreviews,
            onLoadThumbnailPreviewsChange,
        )
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_image_swipe_pages),
            stringResource(Res.string.settings_image_swipe_pages_desc),
            swipeToTurnPages,
            onSwipeToTurnPagesChange,
        )
        // comics: a tap in the middle can turn into a swipe; open the controls on purpose instead
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_image_controls_double_tap),
            stringResource(Res.string.settings_image_controls_double_tap_desc),
            controlsByDoubleTap,
            onControlsByDoubleTapChange,
        )
        if (platform == PlatformType.MOBILE) {
            RowDivider()
            HubSwitchRow(
                stringResource(Res.string.settings_image_volume_key_navigation),
                stringResource(Res.string.settings_image_volume_key_navigation_desc),
                volumeKeysNavigation,
                onVolumeKeysNavigationChange,
            )
        }
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_image_preload_downloaded),
            stringResource(Res.string.settings_image_preload_downloaded_description),
            preloadDownloaded,
            onPreloadDownloadedChange,
        )
        RowDivider()
        HubActionRow(
            stringResource(Res.string.settings_image_clear_cache),
            stringResource(Res.string.settings_image_clear_cache_desc),
        ) {
            FilledTonalButton(onClick = onCacheClear) {
                Text(stringResource(Res.string.settings_image_clear_cache_button))
            }
        }
    }

    if (isOnnxRuntimeSupported()) {
        OnnxRuntimeSettingsContent(
            executionProvider = onnxRuntimeSettingsState.currentExecutionProvider,
            availableDevices = onnxRuntimeSettingsState.availableDevices,
            deviceId = onnxRuntimeSettingsState.deviceId.collectAsState().value,
            onDeviceIdChange = onnxRuntimeSettingsState::onDeviceIdChange,
            upscaleMode = onnxRuntimeSettingsState.upscaleMode.collectAsState().value,
            onUpscaleModeChange = onnxRuntimeSettingsState::onUpscaleModeChange,
            upscalerTileSize = onnxRuntimeSettingsState.upscalerTileSize.collectAsState().value,
            onUpscalerTileSizeChange = onnxRuntimeSettingsState::onTileSizeChange,
            upscaleModelPath = onnxRuntimeSettingsState.upscaleModelPath.collectAsState().value,
            onUpscaleModelPathChange = onnxRuntimeSettingsState::onUpscaleModelPathChange,
            onOrtInstall = onnxRuntimeSettingsState::onInstallRequest,
            mangaJaNaiIsInstalled = onnxRuntimeSettingsState.mangaJaNaiIsInstalled.collectAsState().value,
            onMangaJaNaiDownload = onnxRuntimeSettingsState::onMangaJaNaiDownloadRequest,
            panelModelIsDownloaded = onnxRuntimeSettingsState.panelModelIsDownloaded.collectAsState().value,
            onPanelDetectionModelDownloadRequest = onnxRuntimeSettingsState::onPanelDetectionModelDownloadRequest
        )
    }
}
