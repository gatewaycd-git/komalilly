// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komelia.settings.model.AlphabetStripStyle
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.KomgaAuthenticationState
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.sse.KomgaEvent

val LocalViewModelFactory = compositionLocalOf<ViewModelFactory> { error("ViewModel factory is not set") }

val LocalNotifications = compositionLocalOf<AppNotifications> { error("Toaster is not set") }
val LocalKomgaEvents = compositionLocalOf<SharedFlow<KomgaEvent>> { error("Komga events are not set") }
val LocalKomfIntegration = compositionLocalOf { flowOf(false) }
val LocalKomfMangaBakaIntegration = compositionLocalOf { flowOf(false) }
val LocalKeyEvents = compositionLocalOf<SharedFlow<KeyEvent>> { error("Key events are not set") }
val LocalWindowWidth = compositionLocalOf<WindowSizeClass> { error("Window size is not set") }
val LocalWindowHeight = compositionLocalOf<WindowSizeClass> { error("Window size is not set") }
val LocalPlatform = compositionLocalOf<PlatformType> { error("Platform type is not set") }
val LocalTheme = compositionLocalOf { Theme.DEFAULT }

/** Settings > Appearance > Show file details: size, format and file path on book pages. */
val LocalShowFileDetails = compositionLocalOf { false }

/** Settings > Library & browsing > Endless scrolling: Browse loads more while scrolling instead of page numbers. */
val LocalEndlessScroll = compositionLocalOf { true }

/** Settings > Library & browsing > Search button on the bottom bar (off: Browse already has search). */
val LocalShowSearchTab = compositionLocalOf { false }

/** Settings > Library & browsing > Hide edit and library tools: edit buttons, Analyze and Refresh metadata. */
val LocalHideLibraryTools = compositionLocalOf { true }

/** fork: Settings > Library & browsing > "Hide edit tools for local libraries" (off by default). */
val LocalHideLocalEditTools = compositionLocalOf { false }

/** fork: Experimental "Count shows total books": the series Count badge counts all books, not those left to read. */
val LocalSeriesCountTotal = compositionLocalOf { false }

/** fork: Library & browsing "A-Z strip in Browse" (on by default). */
val LocalAlphabetStrip = compositionLocalOf { true }

/** fork: how the A-Z strip looks (Library & browsing > Strip style; Pill by default). */
val LocalAlphabetStripStyle = compositionLocalOf { AlphabetStripStyle.PILL }

/** Downloaded books per series (series cards show a badge); null where there are no downloads (web). */
/** Series with a book downloading (its progress, 0..1) or waiting to (null), for the badge on series cards. */
val LocalDownloadingSeries = staticCompositionLocalOf<kotlinx.coroutines.flow.StateFlow<Map<snd.komga.client.series
    .KomgaSeriesId, Float?>>?> { null }
val LocalDownloadedSeriesCounts = staticCompositionLocalOf<kotlinx.coroutines.flow.StateFlow<Map<snd.komga.client.series
    .KomgaSeriesId, Int>>?> { null }
val LocalWindowState = compositionLocalOf<AppWindowState> { error("Window state was not initialized") }
val LocalLibraries = compositionLocalOf<StateFlow<List<KomgaLibrary>>> { error("Libraries were not initialized") }
val LocalReloadEvents = staticCompositionLocalOf<SharedFlow<Unit>> { error("Reload event flow was not initialized") }
val LocalBookDownloadEvents =
    staticCompositionLocalOf<SharedFlow<DownloadEvent>?> { error("Book download event flow was not initialized") }
val LocalOfflineAvailable = compositionLocalOf { false }

/** fork: "Find details" exists in this app (desktop and Android, not the web app). */
val LocalFindDetailsAvailable = compositionLocalOf { false }
val LocalOfflineMode = staticCompositionLocalOf<StateFlow<Boolean>> { error("offline mode flow was not initialized") }
val LocalKomgaState = staticCompositionLocalOf<KomgaAuthenticationState> { error("komga state was not initialized") }
