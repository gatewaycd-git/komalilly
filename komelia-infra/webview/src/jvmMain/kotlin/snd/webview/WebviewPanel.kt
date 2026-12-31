// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Color
import java.awt.Component
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.event.AncestorEvent
import javax.swing.event.AncestorListener

class WebviewPanel(
    private val onCreated: (KomeliaWebview) -> Unit,
    private val onFailed: (WebviewFailure) -> Unit,
    /** fork (27 Dec): right before it is closed */
    private val onClosing: (KomeliaWebview) -> Unit = {},
) : JPanel() {

    private val drawSurface: Component = Canvas().apply { background = Color.black }
    private var webview: KomeliaWebview? = null
    private var isGone = false
    private val lock = Any()
    private var window: Window? = null

    /** The window came forward again: the app's own content has the keyboard then, not the page. */
    private val giveKeyboardAgain = object : WindowAdapter() {
        override fun windowGainedFocus(e: WindowEvent) = giveKeyboard()
    }

    init {
        background = Color.black
        layout = BorderLayout()
        add(drawSurface, BorderLayout.CENTER)
        addAncestorListener(
            object : AncestorListener {
                override fun ancestorAdded(event: AncestorEvent) {
                    KomeliaWebview.webview(
                        window = drawSurface,
                        onLoad = { place(it, event.component.width, event.component.height) },
                        onFailed = { if (!synchronized(lock) { isGone }) onFailed(it) },
                    )
                }

                override fun ancestorRemoved(event: AncestorEvent) {}

                override fun ancestorMoved(event: AncestorEvent) {}
            }
        )
        addComponentListener(object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) {
                val shown = synchronized(lock) { webview } ?: return
                if (e.component.width == 0 || e.component.height == 0) return
                shown.ifOpen { shown.updateSize(e.component.width, e.component.height) }
            }
        })
    }

    private fun place(created: KomeliaWebview, width: Int, height: Int) {
        val isLate = synchronized(lock) {
            webview = created
            isGone
        }
        if (isLate) {
            created.close()
            return
        }
        created.ifOpen { created.updateSize(width, height) }
        onCreated(created)
        SwingUtilities.invokeLater(::giveKeyboard)
    }

    /**
     * fork (26 Dec): the page is a window of the system's own, and got no keys until it was clicked: the arrows didn't
     * turn the pages. Not while another window is in use: it would take the keyboard away from there.
     */
    private fun giveKeyboard() {
        val shown = synchronized(lock) { webview } ?: return
        if (window?.isFocused != true) return
        try {
            shown.ifOpen { shown.focus() }
        } catch (e: UnsatisfiedLinkError) {
            // built with an older library: a click still does it
            logger.warn(e) { "the page can't be given the keyboard" }
        }
    }

    override fun addNotify() {
        synchronized(lock) { isGone = false }
        super.addNotify()
        window = SwingUtilities.getWindowAncestor(this)?.also { it.addWindowFocusListener(giveKeyboardAgain) }
    }

    /**
     * fork (24 Dec): the page has no place any more, so it ends, however the reader was left and also when it was still
     * being made. Going on, it kept the thread that all pages are made in, and could stop the whole app.
     */
    override fun removeNotify() {
        val shown = synchronized(lock) {
            isGone = true
            webview.also { webview = null }
        }
        shown?.let { onClosing(it) }
        shown?.close()
        window?.removeWindowFocusListener(giveKeyboardAgain)
        window = null
        super.removeNotify()
    }
}