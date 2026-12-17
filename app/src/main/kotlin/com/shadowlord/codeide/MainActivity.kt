package com.shadowlord.codeide

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.snackbar.Snackbar
import java.io.File
import com.shadowlord.codeide.git.GitAccount
import com.shadowlord.codeide.git.GitParse

/**
 * First run: onboarding (pick a distro, it downloads in the background).
 * Then the IDE. Tablet (smallest width >= 600dp): activity bar | explorer | editor + terminal | status bar.
 * Phone: top bar, editor, terminal with extra keys, download card, bottom navigation; explorer is a drawer.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var terminal: TerminalPanel
    private lateinit var editorArea: EditorArea
    private lateinit var explorer: ExplorerPanel
    private var pendingVolume: Volume? = null
    private lateinit var preview: PreviewPanel
    private var drawer: DrawerLayout? = null
    private val handler = Handler(Looper.getMainLooper())

    private var verticalDividerView: View? = null
    private var horizontalDividerView: View? = null
    private var layoutBannerView: View? = null

    // The open folder, carried over when the screen is rebuilt (theme change, or Android restarting the app).
    private var savedRoot: String? = null
    private var savedFolders: List<String> = emptyList()

    private val shortcuts by lazy {
        AppShortcuts.Actions(
            toggleSidebar = { toggleSidebar() },
            togglePanel = { toggle(terminal) },
            newFile = { explorer.newFile() },
            run = { runCurrent() },
        )
    }

    private val tablet get() = resources.configuration.smallestScreenWidthDp >= 600

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedRoot = savedInstanceState?.getString(STATE_ROOT)
        savedFolders = savedInstanceState?.getStringArrayList(STATE_FOLDERS) ?: emptyList()
        Ui.apply(Extensions.findTheme(this, Prefs.theme(this)))
        styleWindow()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val d = drawer
                if (d != null && d.isDrawerOpen(Gravity.START)) {
                    d.closeDrawers()
                } else if (::preview.isInitialized && preview.visibility == View.VISIBLE) {
                    // Back inside the page first, then close the panel.
                    if (!preview.goBack()) hidePreview()
                } else {
                    // Leave the app without closing it, so the terminal stays as it is.
                    moveTaskToBack(true)
                }
            }
        })

        if (Prefs.onboarded(this)) showMain() else showOnboarding()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::explorer.isInitialized) return
        val root = explorer.root ?: return
        outState.putString(STATE_ROOT, root.path)
        outState.putStringArrayList(STATE_FOLDERS, explorer.expandedFolders())
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_TAB) {
            if (::terminal.isInitialized) {
                terminal.switchTab(if (event.isShiftPressed) -1 else 1)
                return true
            }
        }
        if (::explorer.isInitialized && AppShortcuts.handle(event, shortcuts)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        if (::editorArea.isInitialized) editorArea.saveAll()
        if (::preview.isInitialized) preview.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::preview.isInitialized) preview.resume()
    }

    override fun onDestroy() {
        if (::preview.isInitialized) preview.destroy()
        super.onDestroy()
    }

    private fun styleWindow() {
        window.statusBarColor = Ui.SIDE
        window.navigationBarColor = Ui.BG
        val light = Ui.isLight()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    // ---------------------------------------------------------------- onboarding

    private fun showOnboarding() {
        setContentView(OnboardingView(this, tablet) { distro ->
            Prefs.setOnboarded(this, true)
            if (distro != null) {
                Prefs.setDistro(this, distro.id)
                DownloadTracker.update(DownloadState(distro, Phase.RESOLVING))
                DistroDownloadService.start(this, distro.id)
            }
            showMain()
        })
    }

    // ---------------------------------------------------------------- main UI

    private fun showMain() {
        moveOldProjects()
        seedDemoProject()
        terminal = TerminalPanel(this, filesDir)
        editorArea = EditorArea(this) { runCurrent() }
        explorer = ExplorerPanel(this, { openFile(it) }, { chooseStorage(it) })
        explorer.onNewProject = { showNewProject() }
        preview = PreviewPanel(this, sideBorder = tablet) { hidePreview() }
        editorArea.attachPreviewTab(preview)
        terminal.onServerFound = { port -> serverFound(port) }
        // A new username has its own home folder, so open that one.
        terminal.onUserChanged = { val home = seedDemoProject(); if (explorer.root != null) explorer.setRoot(home) }
        terminal.onOpenJupyter = { openJupyter() }
        editorArea.setHome(
            HomeView(
                this, tablet,
                HomeActions(
                    newFile = { explorer.newFile() },
                    newProject = { showNewProject() },
                    openFolder = { explorer.showRootMenu(it) },
                    cloneRepository = { showClone() },
                    openTerminal = { showTerminal() },
                    extensions = { showExtensions() },
                    chooseDistro = { Prefs.setOnboarded(this, false); recreate() },
                    openFile = { openFile(it) },
                ),
            ),
        )

        setContentView(if (tablet) buildTablet() else buildPhone())

        val previous = explorer.onRootChanged
        explorer.onRootChanged = {
            previous?.invoke(it)
            Prefs.setRoot(this, it.path)
            Prefs.addRecentRoot(this, it.path)
        }
        // The explorer starts empty on a fresh launch. After a rebuild it shows the folder that was open.
        savedRoot?.let { File(remap(it)) }?.takeIf { it.isDirectory }
            ?.let { explorer.setRoot(it, savedFolders.map { path -> remap(path) }) }

        // Restore the tabs from the previous run
        val open = Prefs.openFiles(this)
        val current = Prefs.currentFile(this)
        open.map { File(remap(it)) }.filter { it.isFile }.forEach { editorArea.open(it) }
        if (current != null) {
            File(remap(current)).takeIf { it.isFile }?.let { editorArea.open(it) }
        } else if (open.isNotEmpty()) {
            editorArea.showHome()
        }
    }

    private fun buildTablet(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.ACTIVITY)
            setPadding(0, dp(6), 0, dp(6))
        }
        val itemLp = { lp(dp(56), dp(48)) }
        bar.addView(activityItem(R.drawable.ic_home, "Home", false) { editorArea.showHome() }, itemLp())
        bar.addView(activityItem(R.drawable.ic_files, "Files", true) { toggle(explorer) }, itemLp())
        bar.addView(activityItem(R.drawable.ic_search, "Search", false) { soon("Search") }, itemLp())
        bar.addView(activityItem(R.drawable.ic_git, "Git", false) { showGit() }, itemLp())
        bar.addView(activityItem(R.drawable.ic_run, "Run", false) { runCurrent() }, itemLp())
        bar.addView(activityItem(R.drawable.ic_preview, "Preview", false) { togglePreview() }, itemLp())
        bar.addView(activityItem(R.drawable.ic_extensions, "Extensions", false) { showExtensions() }, itemLp())
        bar.addView(activityItem(R.drawable.ic_terminal, "Terminal", false) { toggle(terminal) }, itemLp())
        bar.addView(View(this), lp(dp(56), 0, 1f))
        bar.addView(activityItem(R.drawable.ic_settings, "Settings", false) { showSettings() }, itemLp())
        row.addView(bar, lp(dp(56), MATCH))

        row.addView(explorer, lp(dp(Prefs.explorerWidth(this)), MATCH))

        val vDivider = View(this).apply { setBackgroundColor(Ui.BORDER) }
        verticalDividerView = vDivider

        var startX = 0f
        var startW = 0
        vDivider.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startW = explorer.width
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - startX).toInt()
                    val newW = (startW + dx).coerceIn(dp(120), dp(550))
                    explorer.layoutParams = explorer.layoutParams.apply { width = newW }
                    explorer.requestLayout()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wDp = (explorer.width / resources.displayMetrics.density).toInt()
                    Prefs.setExplorerWidth(this@MainActivity, wDp)
                    true
                }
                else -> false
            }
        }
        row.addView(vDivider, lp(dp(6), MATCH))

        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        center.addView(editorArea, lp(MATCH, 0, 1f))

        val hDivider = View(this).apply { setBackgroundColor(Ui.BORDER) }
        horizontalDividerView = hDivider

        var startY = 0f
        var startH = 0
        hDivider.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    startH = terminal.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (startY - event.rawY).toInt()
                    val newH = (startH + dy).coerceIn(dp(120), dp(600))
                    terminal.layoutParams = terminal.layoutParams.apply { height = newH }
                    terminal.requestLayout()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val hDp = (terminal.height / resources.displayMetrics.density).toInt()
                    Prefs.setTerminalHeight(this@MainActivity, hDp)
                    true
                }
                else -> false
            }
        }
        center.addView(hDivider, lp(MATCH, dp(6)))
        center.addView(terminal, lp(MATCH, dp(Prefs.terminalHeight(this))))
        row.addView(center, lp(0, MATCH, 1f))
        root.addView(row, lp(MATCH, 0, 1f))

        // Status bar: path on the left, background task (download) at the bottom right
        val status = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.STATUS)
            setPadding(dp(14), 0, dp(8), 0)
        }
        val path = TextView(this).apply { textSize = 12f; setTextColor(Ui.STATUS_TEXT); maxLines = 1 }
        explorer.onRootChanged = { path.text = it.absolutePath }
        explorer.onRootClosed = { path.text = "" }
        status.addView(path, lp(0, WRAP, 1f))
        status.addView(DownloadStrip(this), lp(WRAP, MATCH))
        status.addView(
            TextView(this).apply { text = "UTF-8"; textSize = 12f; setTextColor(Ui.STATUS_TEXT) },
            lp(WRAP, WRAP).apply { leftMargin = dp(14) },
        )
        root.addView(status, lp(MATCH, dp(30)))
        return root
    }

    private fun buildPhone(): View {
        val d = DrawerLayout(this)
        drawer = d

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.SIDE)
            setPadding(dp(4), 0, dp(8), 0)
        }
        top.addView(iconButton(R.drawable.ic_menu, Ui.TEXT, "Explorer") { d.openDrawer(Gravity.START) }, lp(dp(44), dp(44)))
        val title = TextView(this).apply {
            text = "DroidCode"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
            maxLines = 1
        }
        val sub = TextView(this).apply { textSize = 11f; setTextColor(Ui.DIM); maxLines = 1 }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), 0, 0, 0)
            addView(title, lp(MATCH, WRAP))
            addView(sub, lp(MATCH, WRAP))
            setOnClickListener { editorArea.showHome() }
        }
        top.addView(titles, lp(0, WRAP, 1f))
        top.addView(iconButton(R.drawable.ic_extensions, Ui.TEXT, "Extensions") { showExtensions() }, lp(dp(44), dp(44)))
        val run = iconButton(R.drawable.ic_run, Color.WHITE, "Run") { runCurrent() }
        run.background = rounded(Ui.GREEN, 22)
        top.addView(run, lp(dp(44), dp(44)).apply { leftMargin = dp(4) })
        content.addView(top, lp(MATCH, dp(56)))

        editorArea.onCurrentChanged = { f ->
            title.text = f?.name ?: "DroidCode"
            sub.text = f?.parent ?: ""
        }
        content.addView(editorArea, lp(MATCH, 0, 1f))
        content.addView(terminal, lp(MATCH, dp(Prefs.terminalHeight(this))))
        content.addView(
            DownloadPill(this),
            lp(MATCH, WRAP).apply { setMargins(dp(10), dp(8), dp(10), dp(8)) },
        )

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Ui.ACTIVITY)
        }
        nav.addView(navItem(R.drawable.ic_home, "Home") { editorArea.showHome() }, lp(0, MATCH, 1f))
        nav.addView(navItem(R.drawable.ic_files, "Files") { d.openDrawer(Gravity.START) }, lp(0, MATCH, 1f))
        nav.addView(navItem(R.drawable.ic_search, "Search") { soon("Search") }, lp(0, MATCH, 1f))
        nav.addView(navItem(R.drawable.ic_git, "Git") { showGit() }, lp(0, MATCH, 1f))
        nav.addView(navItem(R.drawable.ic_preview, "Preview") { togglePreview() }, lp(0, MATCH, 1f))
        nav.addView(navItem(R.drawable.ic_terminal, "Terminal") { toggle(terminal) }, lp(0, MATCH, 1f))
        content.addView(nav, lp(MATCH, dp(60)))

        d.addView(content, DrawerLayout.LayoutParams(MATCH, MATCH))
        d.addView(explorer, DrawerLayout.LayoutParams(dp(300), MATCH, Gravity.START))
        return d
    }

    private fun activityItem(res: Int, desc: String, active: Boolean, onClick: () -> Unit): View {
        val f = FrameLayout(this)
        f.addView(
            iconButton(res, if (active) Ui.STRONG else Ui.ICON, desc) { onClick() },
            FrameLayout.LayoutParams(dp(56), dp(48)),
        )
        if (active) {
            f.addView(View(this).apply { setBackgroundColor(Ui.STRONG) }, FrameLayout.LayoutParams(dp(2), dp(48)))
        }
        return f
    }

    private fun navItem(res: Int, label: String, onClick: () -> Unit): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(rippleRes())
            setOnClickListener { onClick() }
        }
        col.addView(ImageView(this).apply {
            setImageResource(res)
            setColorFilter(Ui.DIM)
            contentDescription = label
        }, lp(dp(24), dp(24)))
        col.addView(TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
        }, lp(WRAP, WRAP))
        return col
    }

    // ---------------------------------------------------------------- actions

    private fun toggle(v: View) {
        v.visibility = if (v.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun toggleSidebar() {
        val d = drawer
        when {
            d == null -> toggle(explorer)
            d.isDrawerOpen(Gravity.START) -> d.closeDrawers()
            else -> d.openDrawer(Gravity.START)
        }
    }

    private fun showTerminal() {
        terminal.visibility = View.VISIBLE
        terminal.requestFocus()
    }

    private fun showPreview(url: String? = null) {
        editorArea.showPreviewTab(url)
        drawer?.closeDrawers()
    }

    private fun hidePreview() {
        editorArea.closePreviewTab()
    }

    private fun togglePreview() {
        if (preview.visibility == View.VISIBLE) hidePreview() else showPreview()
    }

    /** The terminal printed that a server is listening: remember it and offer to open it. */
    private fun serverFound(port: Int) {
        val url = "http://localhost:$port"
        preview.suggested = url
        Snackbar.make(findViewById<View>(android.R.id.content), "Server running on port $port", Snackbar.LENGTH_LONG)
            .setAction("Preview") { showPreview(url) }
            .show()
    }

    private fun soon(what: String) {
        Toast.makeText(this, "$what is coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun showSettings() {
        SettingsDialog(this, tablet, onEditLayout = { enterLayoutEditMode() }) {
            val themeKey = Prefs.theme(this)
            Ui.apply(Extensions.findTheme(this, themeKey))
            styleWindow()
            if (::editorArea.isInitialized) editorArea.applySettings()
        }.show()
    }

    private fun enterLayoutEditMode() {
        if (layoutBannerView != null) return
        verticalDividerView?.setBackgroundColor(Ui.ACCENT)
        horizontalDividerView?.setBackgroundColor(Ui.ACCENT)

        val rootLayout = window.decorView.findViewById<ViewGroup>(android.R.id.content)
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.ACCENT)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }

        val bannerText = TextView(this).apply {
            text = "📐 RESIZING MODE — Drag blue divider lines left/right or up/down"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.contrastOn(Ui.ACCENT))
        }

        val doneBtn = TextView(this).apply {
            text = "Done"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.ACCENT)
            background = rounded(Color.WHITE, 6)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setOnClickListener {
                verticalDividerView?.setBackgroundColor(Ui.BORDER)
                horizontalDividerView?.setBackgroundColor(Ui.BORDER)
                rootLayout.removeView(banner)
                layoutBannerView = null
                val currentWidthDp = (explorer.width / resources.displayMetrics.density).toInt()
                val currentHeightDp = (terminal.height / resources.displayMetrics.density).toInt()
                Prefs.setExplorerWidth(this@MainActivity, currentWidthDp)
                Prefs.setTerminalHeight(this@MainActivity, currentHeightDp)
                Toast.makeText(this@MainActivity, "Layout dimensions saved!", Toast.LENGTH_SHORT).show()
            }
        }

        banner.addView(bannerText, lp(0, WRAP, 1f))
        banner.addView(doneBtn, lp(WRAP, WRAP))

        val params = FrameLayout.LayoutParams(MATCH, WRAP).apply {
            gravity = Gravity.TOP
            setMargins(dp(16), dp(16), dp(16), 0)
        }
        rootLayout.addView(banner, params)
        layoutBannerView = banner
    }

    private fun showExtensions() {
        ExtensionsDialog(
            this, tablet,
            onApplyTheme = { applyTheme(it) },
            onRunCommand = { cmd -> terminal.visibility = View.VISIBLE; terminal.run(cmd) },
            onInstallLanguage = { packName, scriptId ->
                terminal.visibility = View.VISIBLE
                val tab = terminal.newTab(asRoot = true)
                tab.title = "Install $packName"
                terminal.runFile("Install $packName", "sh " + Linux.installScriptPath(scriptId) + " && exit")
            },
        ).show()
    }

    private fun applyTheme(key: String) {
        Prefs.setTheme(this, key)
        if (::editorArea.isInitialized) editorArea.saveAll()
        recreate()
    }

    private fun openFile(f: File) {
        if (f.extension.equals("ipynb", true)) {
            openJupyter(f)
            return
        }
        editorArea.open(f)
        drawer?.closeDrawers()
    }

    private fun runCurrent() {
        val f = editorArea.currentFile()
        if (f == null) { soon("Run (open a file first)"); return }
        editorArea.saveAll()
        val plan = Languages.plan(f, searchLimit(f))
        if (plan == null) {
            // A plain web page has nothing to run: show it in the preview.
            if (f.extension.lowercase() in setOf("html", "htm")) {
                showPreview(Uri.fromFile(f).toString())
                return
            }
            Toast.makeText(this, "No runner for ." + f.extension + " files yet", Toast.LENGTH_SHORT).show()
            return
        }
        val d = Linux.ready(this)
        if (d == null && plan.tools.isNotEmpty()) {
            Toast.makeText(this, "This needs a Linux environment that has finished installing", Toast.LENGTH_LONG).show()
            return
        }
        terminal.visibility = View.VISIBLE
        val missing = if (d == null) emptyList() else plan.tools.filter { !Linux.has(this, d, it) }
        if (d != null && missing.isNotEmpty()) {
            val unsupported = Linux.writeInstallScript(this, d, missing)
            if (unsupported != null) {
                Toast.makeText(this, unsupported.name + " is not supported on " + d.name, Toast.LENGTH_LONG).show()
                return
            }
            val names = missing.joinToString { it.name }
            Toast.makeText(this, "Installing $names first. Press Run again when it finishes.", Toast.LENGTH_LONG).show()
            terminal.runAsRoot("sh /tmp/.droidcode-install && exit")
            return
        }
        terminal.runFile(f.name, "cd " + shellDir(plan.dir) + " && " + plan.command)
    }

    /** Short ~/... form inside Linux, the real path otherwise (which also works, the app folder is mounted as is). */
    private fun shellDir(dir: File?): String {
        val path = dir?.absolutePath ?: return "/"
        val home = Linux.homeDir(this).absolutePath
        // A root shell has a different home, so ~ would point somewhere else.
        if (Linux.ready(this) == null || Sessions.root || !(path == home || path.startsWith("$home/"))) return Languages.q(path)
        val rest = path.removePrefix(home).removePrefix("/")
        return if (rest.isEmpty()) "~" else "~/" + Languages.q(rest)
    }

    /** Project files (Cargo.toml, package.json, ...) are looked for up to and including the open folder. */
    private fun searchLimit(f: File): File {
        val root = explorer.root
        if (root != null && f.absolutePath.startsWith(root.absolutePath + "/")) return root.parentFile ?: root
        return filesDir
    }

    /** New projects live in ~/projects, which is a real folder in the Linux home. */
    private fun projectsDir(): File = File(Linux.homeDir(this), "projects").apply { mkdirs() }

    /** Earlier versions kept projects in the app folder and mounted them into Linux. Move them into the home. */
    private fun moveOldProjects() {
        val kids = File(filesDir, "projects").listFiles() ?: return
        val target = projectsDir()
        for (k in kids) {
            val dest = File(target, k.name)
            if (!dest.exists()) k.renameTo(dest)
        }
    }

    /** Saved paths from before that move point at the new place. */
    private fun remap(path: String): String {
        val old = File(filesDir, "projects").path
        return if (path == old || path.startsWith("$old/")) projectsDir().path + path.removePrefix(old) else path
    }

    // ---------------------------------------------------------------- git

    private fun showGit() {
        drawer?.closeDrawers()
        GitDialog(
            this, tablet, explorer.root,
            GitHooks(
                openFile = { openFile(it) },
                saveAll = { editorArea.saveAll() },
                changed = { explorer.refresh(); editorArea.reloadFromDisk() },
                installGit = { installGit() },
                clone = { showClone() },
                openFolder = { explorer.showRootMenu(window.decorView) },
            ),
        ).show()
    }

    private fun showClone() {
        drawer?.closeDrawers()
        GitCloneDialog(this, tablet) { url, _ ->
            val parent = projectsDir()
            cloneRepository(url, parent)
        }.show()
    }

    /** The clone runs in the terminal, so its progress is visible; the explorer follows the new folder. */
    private fun cloneRepository(url: String, parent: File) {
        val distro = Linux.ready(this)
        if (distro == null) {
            Toast.makeText(this, "Cloning needs the Linux environment, which has not finished installing", Toast.LENGTH_LONG).show()
            return
        }
        if (!Linux.has(this, distro, Languages.GIT)) {
            installGit()
            return
        }
        val name = GitParse.cloneName(url) ?: return
        try { GitAccount.apply(this) } catch (_: Exception) {} // the credential helper, for private repositories
        terminal.visibility = View.VISIBLE
        terminal.run("cd " + shellDir(parent) + " && GIT_TERMINAL_PROMPT=0 git clone " + Languages.q(url))
        watchNewProject(File(parent, name), listOf("README.md", "readme.md", "README"))
    }

    private fun installGit() {
        val distro = Linux.ready(this) ?: return
        val unsupported = Linux.writeInstallScript(this, distro, listOf(Languages.GIT))
        if (unsupported != null) {
            Toast.makeText(this, unsupported.name + " is not supported on " + distro.name, Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Installing Git. Open the Git screen again when it finishes.", Toast.LENGTH_LONG).show()
        terminal.visibility = View.VISIBLE
        terminal.runAsRoot("sh /tmp/.droidcode-install && exit")
    }

    // ---------------------------------------------------------------- jupyter

    /** Opens Jupyter in the preview, installing it first if needed. */
    /** Opens Jupyter in the preview, installing it first if needed. */
    private fun openJupyter(file: File? = null) {
        val distro = Linux.ready(this)
        if (distro == null) {
            Toast.makeText(this, "Jupyter needs the Linux environment, which has not finished installing", Toast.LENGTH_LONG).show()
            return
        }
        if (!Linux.has(this, distro, Languages.JUPYTER)) {
            val unsupported = Linux.writeInstallScript(this, distro, listOf(Languages.JUPYTER))
            if (unsupported != null) {
                Toast.makeText(this, unsupported.name + " is not supported on " + distro.name, Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(this, "Installing Jupyter. Open it again when it finishes.", Toast.LENGTH_LONG).show()
            terminal.visibility = View.VISIBLE
            terminal.runAsRoot("sh /tmp/.droidcode-install && exit")
            return
        }
        terminal.visibility = View.VISIBLE
        Jupyter.open(terminal, jupyterPath(file)) { url ->
            if (url != null) {
                showPreview(url)
            } else {
                Toast.makeText(this, "Jupyter did not start. See the Jupyter tab in the terminal.", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Path of [file] relative to the Linux home, as Jupyter expects it, or null to open its browser. */
    private fun jupyterPath(file: File?): String? {
        if (file == null) return null
        val home = Linux.homeDir(this).absolutePath
        val path = file.absolutePath
        if (!path.startsWith(home)) return null
        return path.removePrefix(home).trimStart('/')
    }

    // ---------------------------------------------------------------- new project

    private fun showNewProject() {
        drawer?.closeDrawers()
        val home = Linux.homeDir(this).apply { mkdirs() }
        NewProjectDialog(this, tablet, home, projectsDir()) { template, name, option, parent ->
            createProject(template, name, option, parent)
        }.show()
    }

    /**
     * Small starters are written here and open at once. Framework generators run in the terminal, so
     * their progress is visible; the explorer follows the folder while they fill it.
     */
    private fun createProject(template: ProjectTemplate, name: String, option: Boolean, parent: File) {
        val plan = template.plan(name, option)
        val dir = File(parent, name)
        val distro = Linux.ready(this)

        if (plan.command != null) {
            if (distro == null) {
                Toast.makeText(this, "This needs a Linux environment that has finished installing", Toast.LENGTH_LONG).show()
                return
            }
            val missing = template.tools.filter { !Linux.has(this, distro, it) }
            if (missing.isNotEmpty()) {
                val unsupported = Linux.writeInstallScript(this, distro, missing)
                if (unsupported != null) {
                    Toast.makeText(this, unsupported.name + " is not supported on " + distro.name, Toast.LENGTH_LONG).show()
                    return
                }
                val names = missing.joinToString { it.name }
                Toast.makeText(this, "Installing $names first. Create the project again when it finishes.", Toast.LENGTH_LONG).show()
                terminal.visibility = View.VISIBLE
                terminal.runAsRoot("sh /tmp/.droidcode-install && exit")
                return
            }
        }

        if (plan.createsFolder) {
            try {
                for ((path, text) in plan.files) {
                    val file = File(dir, path)
                    file.parentFile?.mkdirs()
                    file.writeText(text)
                }
                dir.mkdirs()
            } catch (e: Exception) {
                Toast.makeText(this, "Could not create the project: " + e.message, Toast.LENGTH_LONG).show()
                return
            }
        }

        val command = plan.command
        if (command == null) {
            explorer.setRoot(dir)
            plan.open.map { File(dir, it) }.firstOrNull { it.isFile }?.let { openFile(it) }
            Toast.makeText(this, "Created $name. Press Run to start it.", Toast.LENGTH_LONG).show()
            return
        }
        val workDir = if (plan.inside) dir else parent
        val after = if (plan.inside) "" else " && cd " + Languages.q(name)
        terminal.visibility = View.VISIBLE
        terminal.run("cd " + shellDir(workDir) + " && " + command + after)
        watchNewProject(dir, plan.open)
    }

    /**
     * While a generator runs, shows the new folder in the explorer as soon as it exists, keeps the file
     * list up to date and opens its first file. Stops when the person opens something else, when the
     * folder has been quiet for a minute, or after half an hour.
     */
    private fun watchNewProject(dir: File, open: List<String>) {
        var shown = false
        var opened = false
        var ticks = 0
        var quiet = 0
        var lastCount = -1
        val tick = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                ticks++
                if (dir.isDirectory) {
                    if (shown && explorer.root != dir) return // the person opened something else
                    if (!shown) {
                        explorer.setRoot(dir)
                        shown = true
                    }
                    val count = dir.list()?.size ?: 0
                    if (count != lastCount) {
                        lastCount = count
                        quiet = 0
                        explorer.refresh()
                    } else {
                        quiet++
                    }
                    if (!opened) {
                        val first = open.map { File(dir, it) }.firstOrNull { it.isFile }
                        if (first != null) {
                            openFile(first)
                            opened = true
                        }
                    }
                    if (opened && quiet >= 30) return
                }
                if (ticks < 900) handler.postDelayed(this, 2000)
            }
        }
        handler.post(tick)
    }

    /** Linux storage opens a picker inside the Linux home; a drive opens one inside that drive. */
    private fun chooseStorage(choice: StorageChoice) {
        when (choice) {
            is StorageChoice.Linux -> {
                val home = Linux.homeDir(this).apply { mkdirs() }
                FolderPicker.show(this, home, bound = home, title = "Linux storage") { explorer.setRoot(it) }
            }
            is StorageChoice.Local -> {
                if (hasStoragePermission()) {
                    openDrivePicker(choice.volume)
                } else {
                    pendingVolume = choice.volume
                    ActivityCompat.requestPermissions(this, STORAGE_PERMS, REQ_STORAGE)
                }
            }
        }
    }

    private fun hasStoragePermission() =
        STORAGE_PERMS.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    private fun openDrivePicker(v: Volume) {
        if (v.root.listFiles() == null) {
            Toast.makeText(this, "Can't read " + v.label + ". Check that it is mounted and try again.", Toast.LENGTH_LONG).show()
            return
        }
        FolderPicker.show(this, v.root, bound = v.root, title = v.label) { explorer.setRoot(it) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE) {
            val volume = pendingVolume
            pendingVolume = null
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                volume?.let { openDrivePicker(it) }
            } else {
                Toast.makeText(this, "Storage permission denied", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Creates ~/projects/demo with a Java and a Dart hello-world the first time the app runs. */
    private fun seedDemoProject(): File {
        val demo = File(projectsDir(), "demo").apply { mkdirs() }
        if (demo.listFiles().isNullOrEmpty()) {
            File(demo, "HelloWorld.java").writeText(
                "public class HelloWorld {\n" +
                        "    public static void main(String[] args) {\n" +
                        "        System.out.println(\"Hello from DroidCode!\");\n" +
                        "    }\n" +
                        "}\n",
            )
            File(demo, "main.dart").writeText("void main() {\n  print('Hello from Dart!');\n}\n")
            File(demo, "README.md").writeText("# Demo project\n\nOpen a file, edit it, then press Run.\n")
        }
        return demo
    }

    private companion object {
        const val REQ_STORAGE = 42
        const val STATE_ROOT = "explorer.root"
        const val STATE_FOLDERS = "explorer.folders"
        val STORAGE_PERMS = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}