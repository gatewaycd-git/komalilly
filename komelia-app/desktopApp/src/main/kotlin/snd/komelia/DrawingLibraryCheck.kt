// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.awt.GraphicsEnvironment
import javax.swing.JOptionPane
import javax.swing.JScrollPane
import javax.swing.JTextArea

/**
 * The app draws through Skiko's native library, which on Linux needs the system's OpenGL library (libGL.so.1).
 * Without it the app used to end before any window opened, saying nothing (the plain .tar.gz and the AppImage don't
 * install what they need; the .deb and .rpm do). The library is now loaded first; when it can't be, the person is
 * told in plain words what is missing, in a small system dialog when there is a screen, and on the terminal.
 */
internal object DrawingLibraryCheck {

    /** Loads the drawing library. Returns the failure, already explained to the person, or null when it loaded. */
    fun loadOrExplain(): Throwable? {
        val failure = try {
            org.jetbrains.skia.impl.Library.staticLoad()
            return null
        } catch (e: Exception) {
            e
        } catch (e: LinkageError) {
            e
        }
        val message = plainMessage(failure)
        val details = failure.stackTraceToString()
        System.err.println(message)
        System.err.println()
        System.err.println("Details: $details")
        showDialog(message, details)
        return failure
    }

    /** What is said: plain words, and what to install when the missing library is known. */
    fun plainMessage(failure: Throwable): String {
        val text = generateSequence(failure) { it.cause }.mapNotNull { it.message }.joinToString(" ")
        return if (text.contains("libGL", ignoreCase = true)) {
            "Komalilly can't start: this system is missing its OpenGL library (libGL), which Komalilly needs to " +
                "draw its window.\n\nInstall it and start Komalilly again:\n" +
                "  Debian and Ubuntu: libgl1\n  Fedora: mesa-libGL\n  Arch: libglvnd"
        } else {
            "Komalilly can't start: the library it draws its window with didn't load on this system.\n\n" +
                "The details below say what was missing; installing that and starting Komalilly again should help."
        }
    }

    private fun showDialog(message: String, details: String) {
        if (GraphicsEnvironment.isHeadless()) return
        try {
            val choice = JOptionPane.showOptionDialog(
                null, message, "Komalilly", JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE,
                null, arrayOf("Close", "Details"), "Close",
            )
            if (choice == 1) {
                val area = JTextArea(details, 20, 80).apply { isEditable = false }
                JOptionPane.showMessageDialog(null, JScrollPane(area), "Komalilly: details", JOptionPane.PLAIN_MESSAGE)
            }
        } catch (e: Exception) {
            // no screen to show it on after all: the terminal has the same words
            System.err.println("(The message couldn't be shown in a window: ${e.message})")
        } catch (e: LinkageError) {
            System.err.println("(The message couldn't be shown in a window: ${e.message})")
        }
    }
}
