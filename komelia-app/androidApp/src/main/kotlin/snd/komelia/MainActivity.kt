// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.content.Context
import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import snd.komelia.ui.common.components.keepSplashIcon
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.window.layout.WindowMetricsCalculator
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.init
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.db.DamagedDatabaseException
import snd.komelia.db.damagedDatabaseIn
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.ui.MainView
import snd.komelia.ui.error.Recovery
import snd.komelia.ui.platform.StartupThemeCache
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import java.io.File

private val logger = KotlinLogging.logger("snd.komelia.KomalillyActivity")
private val initScope = CoroutineScope(Dispatchers.Default)
private val initMutex = Mutex()

/** fork (19 Dec): the damaged database the start stopped at, shown with its repair in place of the app. */
private val damagedStart = MutableStateFlow<DamagedDatabaseException?>(null)

/** The one on screen last: the app itself, or a file opened from another app. */
private val activityInFront = MutableStateFlow<Activity?>(null)

class MainActivity : KomalillyActivity()

/** fork: what the app's own window has in common with that of a file opened from another app ([OpenFileActivity]). */
abstract class KomalillyActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) =
        super.attachBaseContext(AndroidLanguageChoice.inLanguage(newBase))

    /** Shown in place of the app. */
    protected open val fileToOpen: FileToOpen? = null

    /**
     * Keeps what Android is given when it ends an app out of sight, to open it on the same page again. In a file of the
     * app's own: what comes with an intent can be from any other app.
     */
    fun keepPlace() {
        val parcel = Parcel.obtain()
        try {
            val state = Bundle()
            onSaveInstanceState(state)
            parcel.writeBundle(state)
            placeFile().writeBytes(parcel.marshall())
        } catch (e: Exception) {
            logger.warn(e) { "The page that was open can't be kept" }
            placeFile().delete()
        } finally {
            parcel.recycle()
        }
    }

    /** The place of [keepPlace], when the app just started itself again. Only once. */
    private fun placeLeft(isWanted: Boolean): Bundle? {
        val parcel = Parcel.obtain()
        return try {
            val bytes = if (isWanted && placeFile().exists()) placeFile().readBytes() else return null
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            parcel.readBundle(classLoader)?.also { it.keySet() }    // reads it: what can't be read shows here
        } catch (e: Exception) {
            logger.warn(e) { "The page that was open can't be opened again" }
            null
        } finally {
            parcel.recycle()
            placeFile().delete()
        }
    }

    private fun placeFile() = File(noBackupFilesDir, "place-before-restart")

    override fun onResume() {
        super.onResume()
        activityInFront.value = this
    }

    override fun onDestroy() {
        if (hasContent) withContent--
        activityInFront.compareAndSet(this, null)
        super.onDestroy()
    }

    private var hasContent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val startedAgain = intent.getStringExtra(STARTED_AGAIN)
            ?.let { name -> Recovery.entries.firstOrNull { it.name == name } }
        val placeLeft = placeLeft(isWanted = startedAgain == Recovery.WHERE_IT_WAS)
        super.onCreate(savedInstanceState ?: placeLeft)
        // fork: the splash's icon, kept as it closes, so the app's bud carries on in its very place
        keepSplashIcon(this)
        FileKit.init(this)
        activityInFront.value = this

        startApp()

        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        // fork: the last theme, so the first screen isn't drawn in the default colours while the settings load
        val themeCache = StartupThemeCache(applicationContext)
        val startupTheme = themeCache.read()

        hasContent = true
        withContent++
        setContent {
            // fork (19 Dec): a damaged database: what happened and the repair, then the app starts again
            val damaged = damagedStart.collectAsState().value
            if (damaged != null) {
                DamagedDataStart(
                    damaged = damaged,
                    folder = applicationContext.filesDir,
                    onStart = {
                        damagedStart.value = null
                        startApp()
                    },
                    onExit = { finishAndRemoveTask() },
                )
                return@setContent
            }
            val windowSize = rememberWindowSize()
            MainView(
                dependencies = dependencies.collectAsState().value,
                windowWidth = WindowSizeClass.fromDp(windowSize.width),
                windowHeight = WindowSizeClass.fromHeightDp(windowSize.height),
                platformType = PlatformType.MOBILE,
                keyEvents = MutableSharedFlow(),
                startupTheme = startupTheme,
                onThemeSettings = themeCache::write,
                fileToOpen = fileToOpen,
                startedAgain = startedAgain.takeIf { savedInstanceState == null },    // not again when the device turns
            )
        }
    }

    private fun startApp() {
        initScope.launch {
            initMutex.withLock {
                if (dependencies.value == null) {
                    try {
                        val module = AndroidAppModule(
                            context = applicationContext,
                            mainActivity = activityInFront
                        )
                        val deps = module.initDependencies()
                            .copy(languageChoice = AndroidLanguageChoice(applicationContext))
                        dependencies.value = deps
                    } catch (e: Exception) {
                        // fork (19 Dec): a damaged database is shown with its repair; anything else is a fault, as
                        // before
                        damagedStart.value = damagedDatabaseIn(e) ?: throw e
                    }
                }
            }
        }
    }

    companion object {
        const val STARTED_AGAIN = "StartedAgain"

        /** How many are there with something to show. Only used on the main thread. */
        var withContent = 0
            private set

        val inFront: KomalillyActivity? get() = activityInFront.value as? KomalillyActivity
    }
}

@Composable
private fun Activity.rememberWindowSize(): DpSize {
    val configuration = LocalConfiguration.current
    val windowMetrics = remember(configuration) {
        WindowMetricsCalculator.getOrCreate()
            .computeCurrentWindowMetrics(this)
    }
    val windowDpSize = with(LocalDensity.current) {
        windowMetrics.bounds.toComposeRect().size.toDpSize()
    }
    return windowDpSize
}
