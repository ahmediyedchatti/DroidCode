package com.shadowlord.codeide

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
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
import java.util.UUID

/** Tab data holding a single terminal session. */
class TabSession(
    val id: String = UUID.randomUUID().toString(),
    var title: String,
    val session: TerminalSession,
    val isRoot: Boolean = false,
    val distroId: String? = null,
    val quiet: Boolean = false,
    var startedAt: Long = System.currentTimeMillis()
)


/** Keeps terminal sessions alive when the activity is recreated (theme change, rotation, ...). */
object Sessions {
    val tabs = ArrayList<TabSession>()
    var activeIndex = 0
    fun clearAll() {
        tabs.forEach { runCatching { it.session.finishIfRunning() } }
        tabs.clear()
        activeIndex = 0
        distro = null
        quietRun = false
    }

    fun count(): Int = tabs.size
    val activeTab: TabSession?
        get() = tabs.getOrNull(activeIndex) ?: tabs.firstOrNull()

    val main: TerminalSession?
        get() = activeTab?.session

    val root: Boolean
        get() = activeTab?.isRoot == true

    /** Id of the distro [main] runs in, or null for the plain Android shell. */
    var distro: String? = null
    /** True when [main] is a Linux bash that has the __dc helper. */
    var quietRun = false
}

/** Multi-tab terminal view + extra-keys row (Esc, Tab, Ctrl, Alt, arrows, symbols). */
class TerminalPanel(private val activity: Activity, private val home: File) : LinearLayout(activity) {
    private val termView = TerminalView(activity, null)
    private val sessionClient = IdeSessionClient(activity)
    private val viewClient = IdeViewClient(termView)

    private val tabRow = LinearLayout(activity)
    private val ctrlKey: TextView
    private val altKey: TextView
    private var unsubscribe: (() -> Unit)? = null

    /** Called once per port when output says a server is listening, e.g. "Local: http://localhost:5173/". */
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

        // Top bar: Scrollable horizontal tabs + Add Tab (+) button
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.gravity = Gravity.CENTER_VERTICAL

        val tabScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow, FrameLayout.LayoutParams(WRAP, MATCH))
        }

        val addTabBtn = activity.iconButton(R.drawable.ic_close, Ui.DIM, "New Terminal") {
            newTab()
        }.apply {
            rotation = 45f // Turn × icon into + icon
        }

        val userMenuBtn = activity.iconButton(R.drawable.ic_settings, Ui.DIM, "User Settings") {
            userMenu()
        }

        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.SIDE)
            addView(tabScroll, lp(0, MATCH, 1f))
            addView(addTabBtn, lp(dp(36), dp(36)))
            addView(userMenuBtn, lp(dp(36), dp(36)))
        }
        addView(topBar, lp(MATCH, dp(38)))

        sessionClient.view = termView
        termView.setTerminalViewClient(viewClient)
        termView.setTextSize((13 * resources.displayMetrics.scaledDensity).toInt())
        runCatching { Typeface.createFromAsset(activity.assets, "terminal.ttf") }
            .onSuccess { termView.setTypeface(it) }
        termView.isFocusable = true
        termView.isFocusableInTouchMode = true

        val frame = FrameLayout(activity).apply {
            setPadding(dp(14), dp(2), dp(14), dp(8))
            addView(termView, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        addView(frame, lp(MATCH, 0, 1f))

        val keys = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
        }
        fun addKey(v: View) { keys.addView(v, lp(WRAP, dp(40)).apply { rightMargin = dp(6) }) }
        addKey(textKey("Esc") { send("\u001b") })
        addKey(textKey("Tab") { send("\t") })
        ctrlKey = textKey("Ctrl") { viewClient.ctrl = !viewClient.ctrl; updateModifiers() }
        altKey = textKey("Alt") { viewClient.alt = !viewClient.alt; updateModifiers() }
        addKey(ctrlKey)
        addKey(altKey)
        addKey(iconKey(R.drawable.ic_arrow_left, "Left") { send("\u001b[D") })
        addKey(iconKey(R.drawable.ic_arrow_down, "Down") { send("\u001b[B") })
        addKey(iconKey(R.drawable.ic_arrow_up, "Up") { send("\u001b[A") })
        addKey(iconKey(R.drawable.ic_arrow_right, "Right") { send("\u001b[C") })
        for (s in listOf("/", "-", "~", "|", "$", "&", "*")) addKey(textKey(s) { send(s) })

        viewClient.onModifiersChanged = { post { updateModifiers() } }
        val scroller = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Ui.SIDE)
            addView(keys, FrameLayout.LayoutParams(WRAP, dp(52)))
        }
        addView(scroller, lp(MATCH, dp(52)))

        sessionClient.onOutput = {
            if (onServerFound != null && !scanQueued) { scanQueued = true; postDelayed(scan, 700) }
        }
        sessionClient.onFinished = { finished ->
            val active = Sessions.activeTab?.session
            if (finished === active && System.currentTimeMillis() - (Sessions.activeTab?.startedAt ?: 0) > 1500) {
                post { restartActiveTab() }
            }
        }

        attachOrStart()
    }

    private fun attachOrStart() {
        if (Sessions.tabs.isNotEmpty() && Sessions.distro == Linux.ready(activity)?.id) {
            val active = Sessions.activeTab ?: Sessions.tabs.first()
            active.session.updateTerminalSessionClient(sessionClient)
            termView.attachSession(active.session)
            renderTabs()
            keepAlive()
        } else {
            newTab()
        }
    }

    fun newTab(asRoot: Boolean = false): TabSession {
        val count = Sessions.tabs.size + 1
        val distro = Linux.ready(activity)
        val linux = distro?.let { d ->
            runCatching { Linux.command(activity, d, asRoot) }.getOrNull()
        }
        val shell = "/system/bin/sh"
        val command = linux ?: Linux.Command(
            shell,
            arrayOf(shell),
            arrayOf(
                "TERM=xterm-256color",
                "HOME=${home.absolutePath}",
                "SHELL=$shell",
                "PATH=/system/bin:/system/xbin"
            )
        )

        val title = when {
            asRoot -> "root #$count"
            distro != null -> "Term #$count"
            else -> "sh #$count"
        }

        val session = TerminalSession(command.exe, home.absolutePath, command.args, command.env, 2000, sessionClient)
        val tab = TabSession(
            title = title,
            session = session,
            isRoot = asRoot,
            distroId = distro?.id,
            quiet = linux != null && distro != null && Linux.hasBash(activity, distro),
        )

        Sessions.tabs.add(tab)
        Sessions.activeIndex = Sessions.tabs.lastIndex
        Sessions.distro = distro?.id
        Sessions.quietRun = linux != null && distro != null && Linux.hasBash(activity, distro)

        termView.attachSession(session)
        renderTabs()
        keepAlive()
        TerminalService.refresh(activity)
        termView.requestFocus()
        return tab
    }

    fun selectTab(index: Int) {
        if (index !in Sessions.tabs.indices) return
        Sessions.activeIndex = index
        val tab = Sessions.tabs[index]
        Sessions.distro = tab.distroId
        Sessions.quietRun = tab.quiet
        tab.session.updateTerminalSessionClient(sessionClient)
        termView.attachSession(tab.session)
        renderTabs()
        termView.requestFocus()
    }

    fun closeTab(index: Int) {
        if (index !in Sessions.tabs.indices) return
        val tab = Sessions.tabs.removeAt(index)
        tab.session.finishIfRunning()
        TerminalService.refresh(activity)
        if (Sessions.tabs.isEmpty()) {
            newTab()
        } else {
            Sessions.activeIndex = Sessions.activeIndex.coerceIn(0, Sessions.tabs.lastIndex)
            selectTab(Sessions.activeIndex)
        }
    }

    private fun renderTabs() {
        tabRow.removeAllViews()
        for (i in Sessions.tabs.indices) {
            val tab = Sessions.tabs[i]
            val isSelected = i == Sessions.activeIndex

            val titleView = TextView(activity).apply {
                text = tab.title
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (isSelected) Ui.STRONG else Ui.DIM)
                maxLines = 1
            }

            val closeBtn = ImageView(activity).apply {
                setImageResource(R.drawable.ic_close)
                setColorFilter(if (isSelected) Ui.STRONG else Ui.DIM)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener { closeTab(i) }
            }

            val tabContainer = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(6), dp(6))
                setBackgroundColor(if (isSelected) Ui.BG else Ui.TAB_IDLE)
                addView(titleView, lp(WRAP, WRAP))
                if (Sessions.tabs.size > 1) {
                    addView(closeBtn, lp(dp(20), dp(20)).apply { leftMargin = dp(4) })
                }
                setOnClickListener { selectTab(i) }
            }
            tabRow.addView(tabContainer, lp(WRAP, MATCH))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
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
            if (Sessions.distro != d.id) restartActiveTab()
            if (Prefs.user(activity) == null) askUser()
            return
        }
        if (!DistroStore.isDownloaded(activity, d)) return
        if (Linux.installing) {
            postDelayed({ if (isAttachedToWindow) installIfNeeded() }, 1000)
            return
        }
        Linux.install(activity, d) { error ->
            if (error == null && isAttachedToWindow) {
                restartActiveTab()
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
                restartActiveTab()
                if (changed) onUserChanged?.invoke()
            }
        }
    }

    private fun userMenu() {
        if (Linux.ready(activity) == null) return
        val items = arrayOf("Open new root shell tab", "New terminal tab", "Change username")
        AlertDialog.Builder(activity)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> newTab(asRoot = true)
                    1 -> newTab(asRoot = false)
                    else -> askUser()
                }
            }
            .show()
    }

    /** Runs a command in a root shell tab; `exit` there returns or closes tab. */
    fun runAsRoot(command: String) {
        val current = Sessions.activeTab
        if (current == null || !current.isRoot) {
            newTab(asRoot = true)
        }
        post { run(command) }
    }

    private fun restartActiveTab(asRoot: Boolean = false) {
        val idx = Sessions.activeIndex
        if (idx in Sessions.tabs.indices) {
            closeTab(idx)
        }
        newTab(asRoot)
    }

    /** Starts foreground service so Android keeps shell alive. */
    private fun keepAlive() {
        runCatching {
            ContextCompat.startForegroundService(activity, Intent(activity, TerminalService::class.java))
        }
    }

    private fun send(text: String) {
        val activeSession = Sessions.main ?: return
        val b = text.toByteArray(Charsets.UTF_8)
        activeSession.write(b, 0, b.size)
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
        run("\u0015 __dc")
    }

    private fun findServers() {
        val activeSession = Sessions.main ?: return
        val text = activeSession.emulator?.screen?.transcriptText ?: return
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
        val HOST_PORT = Regex("""(?:https?://|(?i:listening|running|serving|started|ready)[^\n]*?)(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1?\]):(\d{2,5})""")
        val PORT_WORD = Regex("""(?i:listening|running|serving|started)[^\n]*?\bport\s*:?\s*(\d{2,5})""")
    }
}
