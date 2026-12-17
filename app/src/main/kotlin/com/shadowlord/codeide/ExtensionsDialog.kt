package com.shadowlord.codeide

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Extensions (themes, commands, install from a URL) and Languages (download compilers and runtimes into Linux). */
class ExtensionsDialog(
    private val activity: Activity,
    private val tablet: Boolean,
    private val onApplyTheme: (String) -> Unit,
    private val onRunCommand: (String) -> Unit,
    /** Runs the install script for a language in a dedicated terminal tab. */
    private val onInstallLanguage: (packName: String, command: String) -> Unit,
) {
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private var dialog: AlertDialog? = null
    private var showingLanguages = false
    private lateinit var about: TextView
    private lateinit var urlRow: LinearLayout
    private lateinit var extensionsTab: TextView
    private lateinit var languagesTab: TextView

    fun show() {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(16), activity.dp(14), activity.dp(16), activity.dp(14))
        }
        root.addView(TextView(activity).apply {
            text = "Extensions"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))
        extensionsTab = pill("Extensions", true) { showTab(languages = false) }
        languagesTab = pill("Languages", false) { showTab(languages = true) }
        val tabs = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(10), 0, activity.dp(4))
        }
        tabs.addView(extensionsTab, lp(WRAP, activity.dp(34)))
        tabs.addView(languagesTab, lp(WRAP, activity.dp(34)).apply { leftMargin = activity.dp(8) })
        root.addView(tabs, lp(MATCH, WRAP))

        about = TextView(activity).apply {
            textSize = 12f
            setTextColor(Ui.DIM)
            setPadding(0, activity.dp(4), 0, activity.dp(12))
        }
        root.addView(about, lp(MATCH, WRAP))

        val input = EditText(activity).apply {
            hint = "https://example.com/extension.json"
            textSize = 13f
            setSingleLine()
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
        }
        val installBtn = pill("Install", true) { install(input.text.toString().trim()) }
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(input, lp(0, WRAP, 1f))
        row.addView(installBtn, lp(WRAP, activity.dp(36)).apply { leftMargin = activity.dp(8) })
        root.addView(row, lp(MATCH, WRAP))
        urlRow = row

        status = TextView(activity).apply {
            textSize = 12f
            setTextColor(Ui.DIM)
            setPadding(0, activity.dp(4), 0, activity.dp(8))
        }
        root.addView(status, lp(MATCH, WRAP))

        list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(list) }
        val maxH = (activity.resources.displayMetrics.heightPixels * 0.5f).toInt()
        root.addView(scroll, lp(MATCH, maxH))

        showTab(languages = false)

        val d = AlertDialog.Builder(activity).setView(root).create()
        d.window?.setBackgroundDrawable(activity.rounded(Ui.BG, 14))
        d.show()
        val w = if (tablet) activity.dp(560) else (activity.resources.displayMetrics.widthPixels * 0.94f).toInt()
        d.window?.setLayout(w, WRAP)
        dialog = d
    }

    private fun showTab(languages: Boolean) {
        showingLanguages = languages
        style(extensionsTab, !languages)
        style(languagesTab, languages)
        urlRow.visibility = if (languages) View.GONE else View.VISIBLE
        status.text = ""
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        if (showingLanguages) {
            listLanguages()
            return
        }
        about.text = "Themes and shell commands. Extensions are plain JSON files; no code from them is ever run automatically."
        val activeTheme = Prefs.theme(activity)
        for (ext in Extensions.all(activity)) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12))
                background = activity.card(Ui.SIDE, Ui.BORDER, 1, 12)
            }
            card.addView(TextView(activity).apply {
                text = ext.name + "  " + ext.version
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Ui.STRONG)
            }, lp(MATCH, WRAP))
            card.addView(TextView(activity).apply {
                text = "by " + ext.author + (if (ext.description.isNotBlank()) "  ·  " + ext.description else "")
                textSize = 12f
                setTextColor(Ui.DIM)
                setPadding(0, activity.dp(2), 0, activity.dp(8))
            }, lp(MATCH, WRAP))

            for (t in ext.themes) {
                val active = t.key == activeTheme
                card.addView(
                    itemRow("Theme: " + t.label, if (active) "Active" else "Apply", !active) { onApplyTheme(t.key) },
                    lp(MATCH, WRAP),
                )
            }
            for (c in ext.commands) {
                card.addView(itemRow("Command: " + c.title, "Run", true) { confirmRun(c) }, lp(MATCH, WRAP))
            }
            if (!ext.builtIn) {
                card.addView(
                    pill("Uninstall", false) {
                        Extensions.uninstall(activity, ext)
                        refresh()
                    },
                    lp(WRAP, activity.dp(32)).apply { topMargin = activity.dp(8) },
                )
            }
            list.addView(card, lp(MATCH, WRAP).apply { bottomMargin = activity.dp(8) })
        }
    }

    private fun listLanguages() {
        val distro = Linux.ready(activity)
        val hasActive = InstallingTracker.hasActiveInstallation()
        val activePack = InstallingTracker.currentInstallingPack()

        about.text = when {
            distro == null -> "Languages are downloaded into Linux. Finish installing a Linux environment first."
            hasActive -> "Installing $activePack in the terminal. Please wait for it to finish before starting another download."
            else -> "Downloaded into " + distro.name + ". Progress shows in the terminal."
        }

        for (pack in Languages.PACKS) {
            val isThisInstalling = InstallingTracker.isInstalling(pack.name)
            val missing = if (distro == null) pack.tools else pack.tools.filter { !Linux.has(activity, distro, it) }
            val supported = distro == null || missing.all { it.install(distro.id, distro.packageManager) != null }

            val label = when {
                isThisInstalling -> "Installing…"
                distro != null && missing.isEmpty() -> "Installed"
                !supported -> "Unavailable"
                else -> "Download"
            }

            // Only allow downloading ONE package at a time to avoid dpkg lock collisions
            val enabled = distro != null && label == "Download" && !hasActive

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(10))
                background = activity.card(Ui.SIDE, Ui.BORDER, 1, 12)
            }
            val text = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            text.addView(TextView(activity).apply {
                this.text = pack.name
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Ui.STRONG)
            }, lp(MATCH, WRAP))
            text.addView(TextView(activity).apply {
                this.text = pack.description
                textSize = 12f
                setTextColor(Ui.DIM)
            }, lp(MATCH, WRAP))
            card.addView(text, lp(0, WRAP, 1f))

            val button = pill(label, enabled) {
                if (enabled && distro != null) confirmDownload(distro, pack, missing)
            }
            if (isThisInstalling) {
                button.text = "Installing…"
                button.setTextColor(Ui.DIM)
                button.background = activity.rounded(Ui.KEY, 8)
                button.alpha = 0.5f
            } else {
                button.alpha = if (enabled) 1f else 0.5f
            }
            card.addView(button, lp(WRAP, activity.dp(32)).apply { leftMargin = activity.dp(8) })
            list.addView(card, lp(MATCH, WRAP).apply { bottomMargin = activity.dp(8) })
        }

        if (hasActive) {
            val resetRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, activity.dp(12), 0, activity.dp(8))
            }
            val resetBtn = TextView(activity).apply {
                text = "Reset Installation Status"
                textSize = 12f
                setTextColor(Ui.DIM)
                setOnClickListener {
                    InstallingTracker.reset()
                    refresh()
                }
            }
            resetRow.addView(resetBtn, lp(WRAP, WRAP))
            list.addView(resetRow, lp(MATCH, WRAP))
        }
    }

    private fun confirmDownload(distro: Distro, pack: LanguagePack, missing: List<Toolchain>) {
        AlertDialog.Builder(activity)
            .setTitle("Download " + pack.name + "?")
            .setMessage(
                "Installs " + missing.joinToString { it.name } + " into " + distro.name + ". It needs internet and storage space.\n\n" +
                    "The terminal will run the installation. Please wait for it to complete before starting another download.",
            )
            .setPositiveButton("Download") { _, _ ->
                val steps = ArrayList<String>()
                for (t in missing) {
                    val cmd = t.install(distro.id, distro.packageManager)
                    if (cmd == null) {
                        status.text = t.name + " is not supported on " + distro.name
                        return@setPositiveButton
                    }
                    steps += cmd
                }
                InstallingTracker.markInstalling(pack.name)
                dialog?.dismiss()
                onInstallLanguage(pack.name, steps.joinToString("\n"))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun itemRow(label: String, button: String, enabled: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, activity.dp(3), 0, activity.dp(3))
        }
        row.addView(TextView(activity).apply {
            text = label
            textSize = 13f
            setTextColor(Ui.TEXT)
        }, lp(0, WRAP, 1f))
        val b = pill(button, enabled) { if (enabled) onClick() }
        b.alpha = if (enabled) 1f else 0.6f
        row.addView(b, lp(WRAP, activity.dp(32)))
        return row
    }

    private fun pill(label: String, filled: Boolean, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setPadding(activity.dp(14), 0, activity.dp(14), 0)
        style(this, filled)
        setOnClickListener { onClick() }
    }

    private fun style(button: TextView, filled: Boolean) {
        button.setTextColor(if (filled) Ui.contrastOn(Ui.ACCENT) else Ui.TEXT)
        button.background = activity.rounded(if (filled) Ui.ACCENT else Ui.KEY, 8)
    }

    private fun confirmRun(c: ExtCommand) {
        AlertDialog.Builder(activity)
            .setTitle("Run \"" + c.title + "\"?")
            .setMessage("This will type the following into the terminal and press Enter:\n\n" + c.shell)
            .setPositiveButton("Run") { _, _ ->
                dialog?.dismiss()
                onRunCommand(c.shell)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun install(url: String) {
        if (url.isEmpty()) { status.text = "Enter the link to an extension.json file"; return }
        status.text = "Downloading…"
        Thread {
            val result = runCatching { Extensions.fetch(url) }
            activity.runOnUiThread {
                result.fold(
                    onSuccess = { (ext, raw) -> status.text = ""; confirmInstall(ext, raw) },
                    onFailure = { status.text = "Could not install: " + (it.message ?: it.javaClass.simpleName) },
                )
            }
        }.start()
    }

    private fun confirmInstall(ext: Extension, raw: String) {
        AlertDialog.Builder(activity)
            .setTitle("Install " + ext.name + "?")
            .setMessage(
                "by " + ext.author + "\n" + ext.themes.size + " theme(s), " + ext.commands.size + " command(s)\n\n" +
                    "Commands only run when you tap Run and confirm. Install only extensions you trust.",
            )
            .setPositiveButton("Install") { _, _ ->
                try {
                    Extensions.save(activity, ext, raw)
                    status.text = "Installed " + ext.name
                    refresh()
                } catch (e: Exception) {
                    status.text = "Could not save: " + e.message
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
