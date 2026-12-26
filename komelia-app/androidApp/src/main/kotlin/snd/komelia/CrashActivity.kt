// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Process
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.setResourceReaderAndroidContext
import snd.komelia.ui.error.ErrorView
import snd.komelia.ui.error.Recovery

/**
 * fork: opened when the app's screen failed, in a process of its own, as the app's ends. It starts the app again, and
 * shows a page only when that has been tried and didn't help.
 */
class CrashActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) =
        super.attachBaseContext(AndroidLanguageChoice.inLanguage(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pageIsShown = savedInstanceState != null
        if (!pageIsShown && startedAgain()) {
            finish()
            return
        }
        // the app's own process, which noted the fault, has ended: nobody else writes the list now
        if (!pageIsShown) faultLog(applicationContext).lastOneClosedIt()
        showPage()
    }

    private fun startedAgain(): Boolean {
        // it ends by itself; started again before that, it would end once more
        intent.getIntExtra(GlobalExceptionHandler.PID, 0).let { if (it > 0) Process.killProcess(it) }
        val now = System.currentTimeMillis()
        val failures = Recovery.recent(readFailures(), now)
        // commit: this process can be ended at any time
        failurePreferences().edit(commit = true) { putString(FAILURES, (failures + now).joinToString(",")) }

        val recovery = Recovery.after(failures, now)
        val file = intent.data
        val next = when {
            recovery == Recovery.STOP -> return false
            file == null -> Intent(this, MainActivity::class.java)
            recovery == Recovery.WHERE_IT_WAS -> Intent(this, OpenFileActivity::class.java)
                .setDataAndType(file, intent.type)
            // it was a file of another app: Home has nothing to do with it
            else -> return false
        }
        next.putExtra(KomalillyActivity.STARTED_AGAIN, recovery.name)
        next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return try {
            startActivity(next)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun failurePreferences() = getSharedPreferences("failures", Context.MODE_PRIVATE)

    private fun readFailures(): List<Long> =
        failurePreferences().getString(FAILURES, null).orEmpty().split(",").mapNotNull { it.toLongOrNull() }

    @OptIn(ExperimentalResourceApi::class)
    private fun showPage() {
        // the page is always dark, whatever the device is set to
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // the app's texts are only made ready in its main process
        setResourceReaderAndroidContext(applicationContext)

        val exceptionData = GlobalExceptionHandler.getExceptionDataFromIntent(intent)
        setContent {
            ErrorView(
                stacktrace = exceptionData?.stacktrace,
                isRestartable = true,
                onRestart = {
                    // what the user does about it counts as a new beginning
                    failurePreferences().edit(commit = true) { remove(FAILURES) }
                    finishAffinity()
                    startActivity(Intent(this@CrashActivity, MainActivity::class.java))
                },
                onExit = { this.finishAndRemoveTask() }
            )
        }
    }

    private companion object {
        const val FAILURES = "at"
    }
}
