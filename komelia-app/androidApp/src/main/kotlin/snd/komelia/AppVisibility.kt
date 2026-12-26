// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.seconds

/** Whether the app is on screen. Turning the device or a look at another app doesn't count: only after a while. */
object AppVisibility : Application.ActivityLifecycleCallbacks {
    private val startedActivities = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val isVisible: Flow<Boolean> = startedActivities
        .map { it > 0 }
        .distinctUntilChanged()
        .transformLatest { visible ->
            if (!visible) delay(GRACE)
            emit(visible)
        }
        .distinctUntilChanged()

    /** At this moment, without waiting whether it comes back. */
    val isVisibleNow: Boolean get() = startedActivities.value > 0

    override fun onActivityStarted(activity: Activity) = startedActivities.update { it + 1 }
    override fun onActivityStopped(activity: Activity) = startedActivities.update { it - 1 }

    /** Before the screen shows anything. */
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
        AndroidLanguageChoice.opened(activity)

    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = AndroidLanguageChoice.closed(activity)

    private val GRACE = 10.seconds
}
