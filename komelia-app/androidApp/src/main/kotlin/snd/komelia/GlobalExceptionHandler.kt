// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.compose.runtime.Recomposer
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import snd.komelia.faults.Fault
import snd.komelia.ui.error.sayWentOn
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.system.exitProcess

private val logger = KotlinLogging.logger("snd.komelia.GlobalExceptionHandler")

/**
 * fork: for what no code caught. Most of it happens in the background and leaves the screen as it is: the app notes it,
 * says so and goes on. When the screen itself can't go on, the app starts itself again ([CrashActivity]).
 */
class GlobalExceptionHandler private constructor(
    private val applicationContext: Context,
    private val defaultHandler: Thread.UncaughtExceptionHandler,
) : Thread.UncaughtExceptionHandler {
    private val startsAgain = AtomicBoolean(false)
    private val saidAt = AtomicLong(0)

    @Serializable
    data class ExceptionData(
        val exceptionName: String,
        val message: String?,
        val stacktrace: String
    )

    override fun uncaughtException(thread: Thread, exception: Throwable) {
        try {
            logger.catching(exception)
            val isMain = thread === Looper.getMainLooper().thread
            when {
                // it isn't set up yet: without what failed there would be nothing but the start-up picture
                dependencies.value == null -> startAgain(exception, isMain)
                !isMain -> goOn(exception)
                threadEnds() -> startAgain(exception, isMain = true)
                // whether the screen was drawn by what failed shows once that has ended
                else -> Handler(Looper.getMainLooper()).postDelayed({
                    if (screenIsDead()) startAgain(exception, isMain = true) else goOn(exception)
                }, ENDED_BY_THEN)
            }
        } catch (_: Throwable) {
            defaultHandler.uncaughtException(thread, exception)
        }
    }

    /** Whether Java asks because the thread ends of it. A coroutine's failure only ends that coroutine. */
    private fun threadEnds(): Boolean = Thread.currentThread().stackTrace
        .any { it.className == "java.lang.Thread" && it.methodName == "dispatchUncaughtException" }

    /** A window whose content is no longer kept up to date shows its last picture and answers to nothing. */
    private fun screenIsDead(): Boolean = Recomposer.runningRecomposers.value.size < KomalillyActivity.withContent

    private fun goOn(exception: Throwable) {
        faults.add(exception, Fault.Outcome.WENT_ON)
        // for whoever reads the device's log (Tools/komalilly-screen-driver does): a fault, though the app goes on
        Log.e(TAG, "Went on after ${exception::class.java.name}. Process: ${applicationContext.packageName}", exception)
        val notifications = dependencies.value?.appNotifications ?: return
        val now = System.currentTimeMillis()
        val before = saidAt.get()
        if (now - before in 0..SAID_ENOUGH || !saidAt.compareAndSet(before, now)) return
        CoroutineScope(Dispatchers.Default).launch {
            try {
                notifications.sayWentOn()
            } catch (e: Exception) {
                logger.warn(e) { "Can't say that something went wrong" }
            }
        }
    }

    private fun startAgain(exception: Throwable, isMain: Boolean) {
        if (!startsAgain.compareAndSet(false, true)) return    // it is at it already
        // out of sight it only ends: Android keeps its place, and the page that failed isn't put before another app
        val opensAgain = AppVisibility.isVisibleNow || dependencies.value == null
        faults.add(exception, if (opensAgain) Fault.Outcome.STARTED_AGAIN else Fault.Outcome.CLOSED)
        if (opensAgain) {
            val data = ExceptionData(
                exceptionName = exception::class.simpleName ?: "Unknown Error",
                message = exception.message,
                // Android refuses to pass on too much, and then there would be no page at all
                stacktrace = exception.stackTraceToString().take(MOST_PASSED_ON)
            )
            val activity = KomalillyActivity.inFront
            if (isMain) activity?.keepPlace()
            val intent = Intent(applicationContext, CrashActivity::class.java).apply {
                putExtra(EXCEPTION, Json.encodeToString(data))
                putExtra(PID, Process.myPid())
                (activity as? OpenFileActivity)?.intent?.let { setDataAndType(it.data, it.type) }
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            applicationContext.startActivity(intent)
        }
        exitProcess(0)
    }

    companion object {
        private const val TAG = "KomalillyRecovery"
        private const val EXCEPTION = "ExceptionData"
        const val PID = "Pid"
        private const val MOST_PASSED_ON = 100_000
        private const val ENDED_BY_THEN = 500L
        private const val SAID_ENOUGH = 60_000L
        private const val PROCESS = ":error_handler"

        /** Whether this is the process of [CrashActivity]: if that fails too, it must not be opened for it again. */
        fun isItsProcess(): Boolean {
            val name = runCatching { File("/proc/self/cmdline").readText() }.getOrDefault("")
            return name.trim('\u0000').endsWith(PROCESS)
        }

        fun initialize(applicationContext: Context) {
            val handler = GlobalExceptionHandler(
                applicationContext,
                Thread.getDefaultUncaughtExceptionHandler() as Thread.UncaughtExceptionHandler,
            )
            Thread.setDefaultUncaughtExceptionHandler(handler)
        }

        fun getExceptionDataFromIntent(intent: Intent): ExceptionData? {
            return try {
                Json.decodeFromString<ExceptionData>(intent.getStringExtra(EXCEPTION)!!)
            } catch (e: Exception) {
                logger.error(e) { "Wasn't able to retrieve throwable from intent" }
                null
            }
        }
    }
}
