package com.shadowlord.codeide

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import java.io.File

/** Keeps the shell alive when the activity is recreated (theme change, rotation, ...). */
object Sessions {
    var main: TerminalSession? = null
    /** Id of the distro [main] runs in, or null for the plain Android shell. */
    var distro: String? = null
    var root = false
    /** True when [main] is a Linux bash that has the __dc helper. */
    var quietRun = false
}

/** Terminal view + extra-keys row (Esc, Tab, Ctrl, Alt, arrows, symbols). */
class TerminalPanel(private val activity: Activity, private val home: File) : LinearLayout(activity) {
    private val termView = TerminalView(activity, null)
    private val sessionClient = IdeSessionClient(activity)
    private val viewClient = IdeViewClient(termView)
    private lateinit var session: TerminalSession
    private var startedAt = 0L
    private val ctrlKey: TextView
    private val altKey: TextView
    private val header = TextView(activity)
    private var unsubscribe: (() -> Unit)? = null

    /** Called once per port when the output says a server is listening, e.g. "Local: http://localhost:5173/". */
    var onServerFound: ((Int) -> Unit)? = null

    /** Called after a different Linux username was chosen (it has its own home folder). */
    var onUserChanged: (() -> Unit)? = null
    private val announced = HashSet<Int>()
    private var scanQueued = false
    private val scan = Runnable { scanQueued = false; findServers() }

    init {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Ui.PANEL)

        addView(activity.divider(), lp(MATCH, 1))
        addView(header.apply {
            text = "TERMINAL"
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(Ui.DIM)
            setPadding(dp(16), dp(8), dp(16), dp(6))
        }, lp(MATCH, WRAP))

        sessionClient.view = termView
        termView.setTerminalViewClient(viewClient)
        termView.setTextSize((13 * resources.displayMetrics.scaledDensity).toInt())
        // Nerd Font (downloaded by fetch-proot.py) so prompt icons show.
        runCatching { Typeface.createFromAsset(activity.assets, "terminal.ttf") }
            .onSuccess { termView.setTypeface(it) }
        termView.isFocusable = true
        termView.isFocusableInTouchMode = true
        // Breathing room so text does not touch the edges or the key row.
        val frame = FrameLayout(activity).apply {
            setPadding(dp(14), dp(2), dp(14), dp(8))
            addView(termView, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        addView(frame, lp(MATCH, 0, 1f))
        header.setOnClickListener { userMenu() }

        val keys = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
        }
        fun add(v: View) { keys.addView(v, lp(WRAP, dp(40)).apply { rightMargin = dp(6) }) }
        add(textKey("Esc") { send("\u001b") })
        add(textKey("Tab") { send("\t") })
        ctrlKey = textKey("Ctrl") { viewClient.ctrl = !viewClient.ctrl; updateModifiers() }
        altKey = textKey("Alt") { viewClient.alt = !viewClient.alt; updateModifiers() }
        add(ctrlKey)
        add(altKey)
        add(iconKey(R.drawable.ic_arrow_left, "Left") { send("\u001b[D") })
        add(iconKey(R.drawable.ic_arrow_down, "Down") { send("\u001b[B") })
        add(iconKey(R.drawable.ic_arrow_up, "Up") { send("\u001b[A") })
        add(iconKey(R.drawable.ic_arrow_right, "Right") { send("\u001b[C") })
        for (s in listOf("/", "-", "~", "|", "$", "&", "*")) add(textKey(s) { send(s) })

        viewClient.onModifiersChanged = { post { updateModifiers() } }
        val scroller = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Ui.SIDE)
            addView(keys, android.widget.FrameLayout.LayoutParams(WRAP, dp(52)))
        }
        addView(scroller, lp(MATCH, dp(52)))

        sessionClient.onOutput = {
            // At most one look every 700 ms, even while output keeps coming.
            if (onServerFound != null && !scanQueued) { scanQueued = true; postDelayed(scan, 700) }
        }
        sessionClient.onFinished = { finished ->
            // Shell exited: start a fresh one, unless it died instantly (avoid a restart loop).
            // Sessions we replaced on purpose are ignored.
            val current = finished === session && finished === Sessions.main
            if (current && System.currentTimeMillis() - startedAt > 1500) post { startSession() }
        }
        attachOrStart()
    }

    private fun attachOrStart() {
        val existing = Sessions.main
        if (existing != null && existing.isRunning && Sessions.distro == Linux.ready(activity)?.id) {
            existing.updateTerminalSessionClient(sessionClient)
            session = existing
            startedAt = 0L
            termView.attachSession(existing)
            keepAlive()
        } else {
            existing?.finishIfRunning()
            startSession()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Fires immediately, and again when a download finishes.
        unsubscribe = DownloadTracker.observe { installIfNeeded() }
    }

    override fun onDetachedFromWindow() {
        unsubscribe?.invoke()
        unsubscribe = null
        super.onDetachedFromWindow()
    }

    private fun installIfNeeded() {
        val d = Catalog.byId(Prefs.distro(activity)) ?: return
        if (Linux.ready(activity) != null) {
            if (Sessions.distro != d.id) restart()
            if (Prefs.user(activity) == null) askUser()
            return
        }
        if (!DistroStore.isDownloaded(activity, d)) return
        header.text = "TERMINAL  ·  Installing ${d.name}, this can take a few minutes…"
        if (Linux.installing) {
            postDelayed({ if (isAttachedToWindow) installIfNeeded() }, 1000)
            return
        }
        Linux.install(activity, d) { error ->
            if (error != null) header.text = "TERMINAL  ·  Install failed: $error"
            else if (isAttachedToWindow) {
                restart()
                if (Prefs.user(activity) == null) askUser()
            }
        }
    }

    private var asking = false

    private fun askUser() {
        if (asking) return
        asking = true
        val input = EditText(activity).apply {
            hint = "username"
            setSingleLine()
            setText(Prefs.user(activity).orEmpty())
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Choose your Linux username")
            .setMessage("Lowercase letters, digits, - and _. Leave it empty to use root.")
            .setView(input)
            .setPositiveButton("OK", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnDismissListener { asking = false }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isNotEmpty() && !name.matches(Regex("[a-z_][a-z0-9_-]{0,30}"))) {
                input.error = "Not a valid username"
            } else {
                val changed = name != Prefs.user(activity).orEmpty()
                Prefs.setUser(activity, name)
                dialog.dismiss()
                restart()
                if (changed) onUserChanged?.invoke()
            }
        }
    }

    private fun userMenu() {
        if (Linux.ready(activity) == null) return
        val name = Prefs.user(activity).orEmpty().ifEmpty { "root" }
        val items = arrayOf("Open root shell (install packages)", "Back to $name", "Change username")
        AlertDialog.Builder(activity)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> restart(asRoot = true)
                    1 -> restart()
                    else -> askUser()
                }
            }
            .show()
    }

    /** Runs a command in a root shell; `exit` there returns to the normal user. */
    fun runAsRoot(command: String) {
        if (!Sessions.root) restart(asRoot = true)
        // Input is dropped until the process exists, so send it after the next layout pass.
        post { run(command) }
    }

    private fun restart(asRoot: Boolean = false) {
        val old = session
        startSession(asRoot)
        old.finishIfRunning()
    }

    private fun startSession(asRoot: Boolean = false) {
        // Signal 9 (137 when proot reports it) means something outside the shell killed it.
        val killed = Sessions.main?.let { !it.isRunning && (it.exitStatus == -9 || it.exitStatus == 137) } == true
        val distro = Linux.ready(activity)
        var problem: String? = null
        val linux = distro?.let { d ->
            runCatching { Linux.command(activity, d, asRoot) }.onFailure { problem = it.message }.getOrNull()
        }
        val shell = "/system/bin/sh"
        val command = linux ?: Linux.Command(
            shell,
            arrayOf(shell),
            arrayOf(
                "TERM=xterm-256color",
                "HOME=${home.absolutePath}",
                "SHELL=$shell",
                "PATH=/system/bin:/system/xbin",
            ),
        )
        header.text = when {
            linux != null -> "TERMINAL  ·  ${distro?.name}  ·  " +
                (if (asRoot) "root" else Prefs.user(activity).orEmpty().ifEmpty { "root" }) + "  ▾"
            problem != null -> "TERMINAL  ·  Android shell ($problem)"
            else -> "TERMINAL"
        }
        if (killed) header.append("  ·  the last shell was killed by the system")
        announced.clear()
        startedAt = System.currentTimeMillis()
        session = TerminalSession(command.exe, home.absolutePath, command.args, command.env, 2000, sessionClient)
        Sessions.main = session
        // Recorded even if proot failed, so we don't keep restarting.
        Sessions.distro = distro?.id
        Sessions.root = asRoot
        Sessions.quietRun = linux != null && distro != null && Linux.hasBash(activity, distro)
        termView.attachSession(session)
        keepAlive()
    }

    /** Starts the foreground service, so Android does not close the app in the background. */
    private fun keepAlive() {
        runCatching {
            ContextCompat.startForegroundService(activity, Intent(activity, TerminalService::class.java))
        }
    }

    private fun send(text: String) {
        val b = text.toByteArray(Charsets.UTF_8)
        session.write(b, 0, b.size)
    }

    /** Types a command into the shell and presses Enter. */
    fun run(command: String) {
        send(command + "\n")
        termView.requestFocus()
    }

    /** Runs a file without showing the command; only [title] and the output appear. */
    fun runFile(title: String, command: String) {
        val d = Linux.ready(activity)
        if (d == null || !Sessions.quietRun) {
            run(command)
            return
        }
        Linux.writeRunScript(activity, d, title, command)
        // Ctrl+U drops anything half-typed; the leading space keeps it out of history.
        run("\u0015 __dc")
    }

    /** Looks through the last part of the output for a line that says a server is up. */
    private fun findServers() {
        val text = session.emulator?.screen?.transcriptText ?: return
        for (line in text.takeLast(6000).lineSequence()) {
            val port = (HOST_PORT.find(line) ?: PORT_WORD.find(line))?.groupValues?.last()?.toIntOrNull() ?: continue
            if (port in 1024..65535 && announced.add(port)) onServerFound?.invoke(port)
        }
    }

    private fun updateModifiers() {
        ctrlKey.background = activity.rounded(if (viewClient.ctrl) Ui.ACCENT else Ui.KEY, 6)
        altKey.background = activity.rounded(if (viewClient.alt) Ui.ACCENT else Ui.KEY, 6)
    }

    private fun textKey(label: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = label
        textSize = 13f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setTextColor(Ui.KEY_TEXT)
        gravity = Gravity.CENTER
        minWidth = dp(46)
        setPadding(dp(10), 0, dp(10), 0)
        background = activity.rounded(Ui.KEY, 6)
        setOnClickListener { onClick() }
    }

    private fun iconKey(res: Int, desc: String, onClick: () -> Unit): ImageView = ImageView(activity).apply {
        setImageResource(res)
        setColorFilter(Ui.KEY_TEXT)
        contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        minimumWidth = dp(46)
        background = activity.rounded(Ui.KEY, 6)
        setOnClickListener { onClick() }
    }

    private companion object {
        /** http://localhost:5173, 127.0.0.1:3000, 0.0.0.0:8000 ... With no http:// the line must say it is listening. */
        val HOST_PORT = Regex("""(?:https?://|(?i:listening|running|serving|started|ready)[^\n]*?)(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1?\]):(\d{2,5})""")

        /** "listening on port 3000", "Serving HTTP on 0.0.0.0 port 8000". */
        val PORT_WORD = Regex("""(?i:listening|running|serving|started)[^\n]*?\bport\s*:?\s*(\d{2,5})""")
    }
}
