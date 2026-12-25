// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Color
import java.awt.Component
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import javax.swing.JPanel
import javax.swing.event.AncestorEvent
import javax.swing.event.AncestorListener

class WebviewPanel(
    private val onCreated: (KomeliaWebview) -> Unit,
    private val onFailed: (WebviewFailure) -> Unit,
) : JPanel() {

    private val drawSurface: Component = Canvas().apply { background = Color.black }
    private var webview: KomeliaWebview? = null
    private var isGone = false
    private val lock = Any()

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
    }

    override fun addNotify() {
        synchronized(lock) { isGone = false }
        super.addNotify()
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
        shown?.close()
        super.removeNotify()
    }
}