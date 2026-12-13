// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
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
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.init
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.ui.MainView
import snd.komelia.ui.platform.StartupThemeCache
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass

private val initScope = CoroutineScope(Dispatchers.Default)
private val initMutex = Mutex()

/** The one on screen last: the app itself, or a file opened from another app. */
private val activityInFront = MutableStateFlow<Activity?>(null)

class MainActivity : KomalillyActivity()

/** fork: what the app's own window has in common with that of a file opened from another app ([OpenFileActivity]). */
abstract class KomalillyActivity : AppCompatActivity() {
    /** Shown in place of the app. */
    protected open val fileToOpen: FileToOpen? = null

    override fun onResume() {
        super.onResume()
        activityInFront.value = this
    }

    override fun onDestroy() {
        activityInFront.compareAndSet(this, null)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // fork: the splash's icon, kept as it closes, so the app's bud carries on in its very place
        keepSplashIcon(this)
        FileKit.init(this)
        activityInFront.value = this

        initScope.launch {
            initMutex.withLock {
                if (dependencies.value == null) {
                    val module = AndroidAppModule(
                        context = applicationContext,
                        mainActivity = activityInFront
                    )
                    val deps = module.initDependencies()
                    dependencies.value = deps
                }
            }
        }

        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        // fork: the last theme, so the first screen isn't drawn in the default colours while the settings load
        val themeCache = StartupThemeCache(applicationContext)
        val startupTheme = themeCache.read()

        setContent {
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
            )
        }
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
