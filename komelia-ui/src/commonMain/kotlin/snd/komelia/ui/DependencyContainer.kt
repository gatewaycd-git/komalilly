// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import snd.komelia.api.ListOwners
import coil3.ImageLoader
import coil3.PlatformContext
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.AppNotifications
import snd.komelia.AppRepositories
import snd.komelia.AppWindowState
import snd.komelia.KomgaAuthenticationState
import snd.komelia.ManagedKomgaEvents
import snd.komelia.faults.FaultLog
import snd.komelia.http.ApiKeyStore
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.KomeliaPanelDetector
import snd.komelia.image.KomeliaUpscaler
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.processing.ColorCorrectionStep
import snd.komelia.komga.api.KomgaApi
import snd.komelia.offline.OfflineDependencies
import snd.komelia.onnxruntime.OnnxRuntime
import snd.komelia.updates.OnnxModelDownloader
import snd.komelia.updates.OnnxRuntimeInstaller
import snd.komf.client.KomfClientFactory
import snd.komelia.heartbeat.ServerHeartbeat

data class DependencyContainer(
    val appRepositories: AppRepositories,
    val apiKeyStore: ApiKeyStore,
    val komgaApi: StateFlow<KomgaApi>,
    val isOffline: StateFlow<Boolean>,
    val komfClientFactory: KomfClientFactory,
    val appNotifications: AppNotifications,
    val komgaSharedState: KomgaAuthenticationState,
    val komgaEvents: ManagedKomgaEvents,

    val coilContext: PlatformContext,
    val coilImageLoader: ImageLoader,

    val imageDecoder: KomeliaImageDecoder,
    val bookImageLoader: BookImageLoader,
    val readerImageFactory: ReaderImageFactory,

    val windowState: AppWindowState,
    val colorCorrectionStep: ColorCorrectionStep,

    val onnxRuntimeInstaller: OnnxRuntimeInstaller?,
    val onnxModelDownloader: OnnxModelDownloader?,
    val onnxRuntime: OnnxRuntime?,
    val upscaler: KomeliaUpscaler?,
    val panelDetector: KomeliaPanelDetector?,

    val offlineDependencies: OfflineDependencies?,
    val serverHeartbeat: ServerHeartbeat? = null,
    /** Online, but the server is down and the app reads from the downloaded data until it's back. */
    val serverDownFallback: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false),
    /** fork: "Find details" (null on the web app, where it isn't offered). */
    val findDetails: snd.komelia.finder.FindDetails? = null,
    /**
     * fork (several servers, step 1): makes [url] the server used, with the sign-in kept for it ([username] the
     * account signed in there); the sign-in screen then signs in with it. Returns once the app talks to [url].
     */
    val switchServer: (suspend (url: String, username: String?) -> Unit)? = null,
    /** fork (several servers): drops the sign-in kept for a server, in use and stored (logging out of it). */
    val forgetSignIn: suspend (url: String) -> Unit = {},
    /** fork (several servers, step 7): the API of a server that isn't the one shown, by address; null for that one */
    val apiOfServer: (url: String) -> KomgaApi? = { null },
    /** fork (several servers, step 7): which server collections and read lists are on */
    val listOwners: ListOwners = ListOwners(),
    /** fork: the account, libraries and Home kept from the last time, to open with before the server answers */
    val rememberedStart: snd.komelia.remembered.RememberedStart? = null,
    /** fork: the faults no code caught, for Settings > Advanced > Problems */
    val faultLog: FaultLog = FaultLog(null),
    /** fork: the language chosen in the app (null on the web app, which follows the browser) */
    val languageChoice: LanguageChoice? = null,
)

