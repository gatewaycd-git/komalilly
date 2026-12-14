// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.app.Application
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationManagerCompat.IMPORTANCE_LOW
import androidx.work.Configuration
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import snd.komelia.offline.mediacontainer.PdfCheck
import snd.komelia.offline.sync.DOWNLOAD_CHANNEL_ID
import snd.komelia.ui.DependencyContainer

val dependencies = MutableStateFlow<DependencyContainer?>(null)
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (PdfCheck.isItsProcess() || GlobalExceptionHandler.isItsProcess()) return
        registerActivityLifecycleCallbacks(AppVisibility)
        GlobalExceptionHandler.initialize(applicationContext)
        setupNotificationChannels()
        initWorkManager()
    }

    private fun setupNotificationChannels() {
        val notificationManager = NotificationManagerCompat.from(this)
        notificationManager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat
                    .Builder(DOWNLOAD_CHANNEL_ID, IMPORTANCE_LOW)
                    .setName("downloads")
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