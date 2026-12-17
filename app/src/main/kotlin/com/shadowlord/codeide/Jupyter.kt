package com.shadowlord.codeide

import android.os.Handler
import android.os.Looper
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Starts a Jupyter Notebook server inside the Linux environment and returns its URL.
 * The server runs in its own terminal tab named "Jupyter" so its log stays visible.
 * Closing that tab stops the server, because proot kills its children on exit.
 */
object Jupyter {
    private const val TOKEN = "droidcode"
    private val PORTS = intArrayOf(8888, 8889, 8890)

    @Volatile private var runningPort = 0
    @Volatile private var starting = false
    private val pending = ArrayList<Pair<String?, (String?) -> Unit>>()
    private val handler = Handler(Looper.getMainLooper())

    private fun listening(port: Int): Boolean = try {
        Socket().use {
            it.connect(InetSocketAddress("127.0.0.1", port), 200)
            true
        }
    } catch (_: Exception) {
        false
    }

    private fun freePort(): Int = PORTS.firstOrNull { !listening(it) } ?: PORTS.last()

    private fun url(port: Int, openPath: String?): String {
        val base = "http://127.0.0.1:$port"
        val path = openPath?.trimStart('/')?.takeIf { it.isNotEmpty() }
        return if (path == null) "$base/?token=$TOKEN"
        else "$base/notebooks/$path?token=$TOKEN"
    }

    /**
     * Opens Jupyter in the preview panel, starting the server in a new terminal tab if needed.
     * [openPath] is a path relative to the Linux home (for example "projects/demo/demo.ipynb"),
     * or null to show Jupyter's file browser. [onOpen] runs on the main thread with the URL,
     * or null if the server did not start.
     */
    fun open(terminal: TerminalPanel, openPath: String? = null, onOpen: (String?) -> Unit) {
        if (runningPort != 0 && listening(runningPort)) {
            onOpen(url(runningPort, openPath))
            return
        }
        pending.add(openPath to onOpen)
        if (starting) return
        starting = true

        val port = freePort()
        val tab = terminal.newTab(asRoot = false)
        terminal.renameTab(tab.id, "Jupyter")
        terminal.run(
            "cd ~ && JUPYTER_TOKEN=$TOKEN jupyter notebook --no-browser --allow-root " +
                    "--ip=127.0.0.1 --port=$port"
        )

        var tries = 0
        fun poll() {
            if (listening(port)) {
                runningPort = port
                starting = false
                val copy = pending.toList()
                pending.clear()
                copy.forEach { (p, cb) -> cb(url(port, p)) }
                return
            }
            if (++tries >= 90) {
                starting = false
                val copy = pending.toList()
                pending.clear()
                copy.forEach { (_, cb) -> cb(null) }
                return
            }
            handler.postDelayed({ poll() }, 1000)
        }
        handler.postDelayed({ poll() }, 1500)
    }
}