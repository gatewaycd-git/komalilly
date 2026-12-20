// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.system.exitProcess

private val logger = KotlinLogging.logger { }

/**
 * Integration-test review item 6 (19 Dec): on Linux Java names files in the encoding of the system's language setting
 * (its locale). Started with one that isn't UTF-8 ("C", "POSIX": over ssh, from some service managers, on a small
 * system) it lists "Café" as "Caf??", a file that isn't there: every book or series with an accent, an umlaut or a
 * Japanese title could not be read. Java takes no option for it (-Dsun.jnu.encoding is ignored, tried 19 Dec), so the
 * app starts itself once more with a UTF-8 language setting; when even that doesn't help, it says so plainly.
 */
internal object FileNameEncoding {
    private const val TRIED = "KOMALILLY_UTF8_TRIED"
    private const val UTF8_LOCALE = "C.UTF-8"
    private const val NANOS_PER_SECOND = 1_000_000_000.0
    private const val QUICK_END_SECONDS = 15

    private fun isUtf8(): Boolean {
        val encoding = System.getProperty("sun.jnu.encoding") ?: return true
        return encoding.equals("UTF-8", ignoreCase = true) || encoding.equals("UTF8", ignoreCase = true)
    }

    /**
     * Linux only, before anything else is started. Returns a problem to put in the Problems list when names with
     * letters outside plain English still can't be read; null when all is well. Doesn't return when the app was
     * started again: it ends with that run.
     */
    fun startAgainIfNeeded(): Throwable? {
        if (isUtf8()) return null
        if (System.getenv(TRIED) != null) return notUtf8()
        val command = ProcessHandle.current().info().command().orElse(null) ?: return notUtf8()
        val arguments = ProcessHandle.current().info().arguments().orElse(emptyArray())
        val startedAt = System.nanoTime()
        val exitCode = try {
            runAgain(command, arguments)
        } catch (e: Exception) {
            // it couldn't be started again: this run goes on, and says what that means
            logger.warn(e) { "Couldn't start again with $UTF8_LOCALE" }
            return notUtf8()
        }
        val seconds = (System.nanoTime() - startedAt) / NANOS_PER_SECOND
        if (exitCode != 0 && seconds < QUICK_END_SECONDS) {
            // it ended with an error at once, so it never really ran: this run goes on, and says what that means
            logger.warn { "The run started again with $UTF8_LOCALE ended at once (exit code $exitCode): going on here" }
            return notUtf8()
        }
        exitProcess(exitCode)
    }

    private fun runAgain(command: String, arguments: Array<String>): Int {
        val builder = ProcessBuilder(listOf(command, *arguments)).inheritIO()
        builder.environment()["LC_ALL"] = UTF8_LOCALE
        builder.environment()["LANG"] = UTF8_LOCALE
        builder.environment()[TRIED] = "1"
        // the packaged launcher marks its run with _JPACKAGE_LAUNCHER; started with the mark it acts as plain java
        // and only prints how java is used (found 20 Dec in the real Linux package)
        builder.environment().keys.removeAll { it.startsWith("_JPACKAGE") }
        val encoding = System.getProperty("sun.jnu.encoding")
        logger.info { "file names are in $encoding: started again with $UTF8_LOCALE" }
        val again = builder.start()
        // stopped from outside (a service manager, kill): the run started again stops with it, never left behind
        Runtime.getRuntime().addShutdownHook(Thread { if (again.isAlive) again.destroy() })
        return again.waitFor()
    }

    private fun notUtf8(): Throwable = IllegalStateException(
        "This system's language setting (locale) doesn't use UTF-8, so Komalilly can't read files and folders whose " +
            "names have letters outside plain English (accents, umlauts, Japanese). Books with such names can't be " +
            "opened. Start Komalilly with a UTF-8 language setting, for example LANG=C.UTF-8, or set one up for " +
            "this system (on Debian and Ubuntu: sudo dpkg-reconfigure locales). Its encoding now: " +
            System.getProperty("sun.jnu.encoding"),
    )
}
