// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.ui.error.downloadsChannelName
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import android.app.Application
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationManagerCompat.IMPORTANCE_LOW
import androidx.work.Configuration
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.io.files.Path
import snd.komelia.faults.FaultLog
import snd.komelia.offline.mediacontainer.PdfCheck
import snd.komelia.offline.sync.DOWNLOAD_CHANNEL_ID
import snd.komelia.ui.DependencyContainer

val dependencies = MutableStateFlow<DependencyContainer?>(null)

/** fork: the faults no code caught; there is one, as they are noted from any thread. */
lateinit var faults: FaultLog
    private set

fun faultLog(context: Context) = FaultLog(
    file = Path(context.filesDir.resolve("faults.json").absolutePath),
    system = "Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}",
)

class App : Application() {
    private val startUpScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        if (PdfCheck.isItsProcess() || GlobalExceptionHandler.isItsProcess()) return
        registerActivityLifecycleCallbacks(AppVisibility)
        faults = faultLog(this)
        GlobalExceptionHandler.initialize(applicationContext)
        AndroidLanguageChoice.handOver(this)
        AndroidLanguageChoice.use(this)
        // at once, as nothing is shown without its channel; then named in the app's language
        setupNotificationChannels("Downloads")
        startUpScope.launch { setupNotificationChannels(downloadsChannelName()) }
        initWorkManager()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        AndroidLanguageChoice.use(this)
    }

    private fun setupNotificationChannels(downloads: String) {
        val notificationManager = NotificationManagerCompat.from(this)
        notificationManager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat
                    .Builder(DOWNLOAD_CHANNEL_ID, IMPORTANCE_LOW)
                    .setName(downloads)
                    .setShowBadge(false)
                    .build()
            )
        )
    }

    private fun initWorkManager() {
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .setWorkerFactory(MyWorkerFactory(dependencies.filterNotNull().map { it.offlineDependencies }))
            .setWorkerCoroutineContext(Dispatchers.IO)
            .build()
        WorkManager.initialize(this, config)
    }
}