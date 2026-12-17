package com.shadowlord.codeide

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula
import io.github.rosemoe.sora.widget.schemes.SchemeEclipse
import io.github.rosemoe.sora.widget.schemes.SchemeGitHub
import io.github.rosemoe.sora.widget.schemes.SchemeNotepadXX
import io.github.rosemoe.sora.widget.schemes.SchemeVS2019
import java.io.File

/**
 * Tab bar + one Sora CodeEditor per open file. Files are auto-saved on tab switch, close and pause.
 * When no file is shown, the home page (or a hint) fills the area.
 */
class EditorArea(
    private val activity: Activity,
    private val onRun: () -> Unit,
) : LinearLayout(activity) {

    private class Tab(
        val file: File,
        val editor: SmartEditor,
        val view: LinearLayout,
        val indicator: View,
        val label: TextView,
        var saved: String,
    )

    private val tabs = ArrayList<Tab>()
    private var current: Tab? = null
    private val tabRow = LinearLayout(activity)
    private val holder = FrameLayout(activity)
    private var previewPanelInstance: PreviewPanel? = null
    private var previewTabContainer: LinearLayout? = null
    private var previewIndicator: View? = null
    private var previewLabel: TextView? = null
    private var emptyView: View = TextView(activity).apply {
        text = "Open a file from the explorer"
        gravity = Gravity.CENTER
        setTextColor(Ui.DIM)
    }

    var onCurrentChanged: ((File?) -> Unit)? = null

    init {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Ui.BG)

        tabRow.orientation = LinearLayout.HORIZONTAL
        val scroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow, FrameLayout.LayoutParams(WRAP, MATCH))
        }
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.SIDE)
        }
        bar.addView(scroll, lp(0, MATCH, 1f))
        bar.addView(activity.iconButton(R.drawable.ic_undo, Ui.DIM, "Undo") { current?.editor?.undo() }, lp(dp(40), dp(40)))
        bar.addView(activity.iconButton(R.drawable.ic_redo, Ui.DIM, "Redo") { current?.editor?.redo() }, lp(dp(40), dp(40)))
        bar.addView(activity.iconButton(R.drawable.ic_save, Ui.DIM, "Save") {
            saveAll()
            toast("Saved")
        }, lp(dp(44), dp(40)))
        bar.addView(activity.iconButton(R.drawable.ic_run, Ui.RUN, "Run") { onRun() }, lp(dp(44), dp(40)))
        addView(bar, lp(MATCH, dp(40)))

        holder.addView(emptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(holder, lp(MATCH, 0, 1f))
    }

    /** Replaces the "open a file" hint with a richer empty state such as the home page. */
    fun setHome(v: View) {
        val wasVisible = emptyView.visibility
        holder.removeView(emptyView)
        emptyView = v
        v.visibility = wasVisible
        holder.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        refreshHome()
    }

    private fun refreshHome() { (emptyView as? HomeView)?.refresh() }

    fun currentFile(): File? = current?.file

    /** Attaches the PreviewPanel as a top tab inside EditorArea alongside open file tabs. */
    fun attachPreviewTab(previewPanel: PreviewPanel) {
        if (previewPanelInstance != null) return
        previewPanelInstance = previewPanel
        previewPanel.visibility = View.GONE
        holder.addView(previewPanel, FrameLayout.LayoutParams(MATCH, MATCH))

        val indicator = View(activity)
        previewIndicator = indicator
        val label = TextView(activity).apply {
            text = "🌐 Preview"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.DIM)
        }
        previewLabel = label

        val close = ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Ui.DIM)
            contentDescription = "Close Preview"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { closePreviewTab() }
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(6), 0)
            addView(label, lp(WRAP, WRAP))
            addView(close, lp(dp(28), dp(28)).apply { leftMargin = dp(6) })
        }

        val view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(indicator, lp(MATCH, dp(2)))
            addView(row, lp(WRAP, 0, 1f))
            setOnClickListener { selectPreviewTab() }
        }
        previewTabContainer = view
        tabRow.addView(view, lp(WRAP, MATCH))
    }

    fun showPreviewTab(url: String? = null) {
        val p = previewPanelInstance ?: return
        previewTabContainer?.visibility = View.VISIBLE
        selectPreviewTab()
        p.open(url)
    }

    fun selectPreviewTab() {
        current?.let { save(it) }
        current = null
        for (t in tabs) {
            t.editor.visibility = View.GONE
            t.view.setBackgroundColor(Ui.TAB_IDLE)
            t.indicator.setBackgroundColor(Color.TRANSPARENT)
            t.label.setTextColor(Ui.DIM)
        }
        emptyView.visibility = View.GONE
        previewPanelInstance?.visibility = View.VISIBLE
        previewTabContainer?.setBackgroundColor(Ui.BG)
        previewIndicator?.setBackgroundColor(Ui.ACCENT)
        previewLabel?.setTextColor(Ui.STRONG)
        onCurrentChanged?.invoke(null)
    }

    fun closePreviewTab() {
        previewPanelInstance?.visibility = View.GONE
        previewTabContainer?.visibility = View.GONE
        val next = tabs.lastOrNull()
        if (next != null) {
            select(next)
        } else {
            showHome()
        }
    }

    /** Shows the home page without closing any tab. */
    fun showHome() {
        current?.let { save(it) }
        current = null
        for (t in tabs) {
            t.editor.visibility = View.GONE
            t.view.setBackgroundColor(Ui.TAB_IDLE)
            t.indicator.setBackgroundColor(Color.TRANSPARENT)
            t.label.setTextColor(Ui.DIM)
        }
        previewPanelInstance?.visibility = View.GONE
        previewTabContainer?.setBackgroundColor(Ui.TAB_IDLE)
        previewIndicator?.setBackgroundColor(Color.TRANSPARENT)
        previewLabel?.setTextColor(Ui.DIM)
        refreshHome()
        emptyView.visibility = View.VISIBLE
        persist()
        onCurrentChanged?.invoke(null)
    }

    fun open(file: File) {
        tabs.firstOrNull { it.file.absolutePath == file.absolutePath }?.let { select(it); return }
        if (file.length() > 2_000_000) { toast("File is too large to edit here"); return }
        val text = try { file.readText() } catch (e: Exception) { toast("Cannot open: ${e.message}"); return }

        val lang = Syntax.languageFor(file)
        val editor = SmartEditor(activity, lang.orEmpty())
        editor.setTypefaceText(Typeface.MONOSPACE)
        editor.setTextSize(Prefs.fontSize(activity))
        editor.tabWidth = Prefs.tabSize(activity)
        editor.isWordwrap = Prefs.wordWrap(activity)
        editor.isLineNumberEnabled = Prefs.lineNumbers(activity)
        editor.props.deleteMultiSpaces = -1 // backspace removes a whole indent step
        applySyntax(editor, lang)
        editor.onSaveShortcut = {
            saveAll()
            toast("Saved")
        }
        editor.setText(text)
        editor.visibility = View.GONE
        holder.addView(editor, FrameLayout.LayoutParams(MATCH, MATCH))

        val indicator = View(activity)
        val label = TextView(activity).apply {
            this.text = file.name
            textSize = 13f
            maxLines = 1
            setTextColor(Ui.DIM)
        }
        val close = ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Ui.DIM)
            contentDescription = "Close " + file.name
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { closeFile(file) }
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(6), 0)
            addView(label, lp(WRAP, WRAP))
            addView(close, lp(dp(28), dp(28)).apply { leftMargin = dp(6) })
        }
        val view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(indicator, lp(MATCH, dp(2)))
            addView(row, lp(WRAP, 0, 1f))
            setOnClickListener { openIfOpen(file) }
        }
        tabRow.addView(view, lp(WRAP, MATCH))

        val tab = Tab(file, editor, view, indicator, label, text)
        tabs.add(tab)
        Prefs.addRecent(activity, file.path)
        select(tab)
    }

    /** TextMate highlighting and suggestions; the plain built-in colours if that is not possible. */
    private fun applySyntax(editor: CodeEditor, lang: String?) {
        if (lang != null) {
            try {
                Syntax.applyTheme(activity)
                val language = Syntax.language(activity, lang)
                if (language != null) {
                    editor.setColorScheme(Syntax.colors())
                    editor.setEditorLanguage(language)
                    return
                }
            } catch (e: Exception) {
                Log.w("EditorArea", "Syntax highlighting failed for $lang", e)
            }
        }
        editor.setColorScheme(scheme())
    }

    private fun scheme(): EditorColorScheme {
        val s: EditorColorScheme = when (Ui.BASE) {
            "darcula" -> SchemeDarcula()
            "github" -> SchemeGitHub()
            "eclipse" -> SchemeEclipse()
            "notepadxx" -> SchemeNotepadXX()
            else -> SchemeVS2019()
        }
        Syntax.paint(s)
        return s
    }

    private fun openIfOpen(file: File) {
        tabs.firstOrNull { it.file.absolutePath == file.absolutePath }?.let { select(it) }
    }

    private fun select(tab: Tab) {
        current?.let { if (it !== tab) save(it) }
        current = tab
        reloadIfChangedOnDisk(tab)
        for (t in tabs) {
            val on = t === tab
            t.editor.visibility = if (on) View.VISIBLE else View.GONE
            t.view.setBackgroundColor(if (on) Ui.BG else Ui.TAB_IDLE)
            t.indicator.setBackgroundColor(if (on) Ui.ACCENT else Color.TRANSPARENT)
            t.label.setTextColor(if (on) Ui.STRONG else Ui.DIM)
        }
        emptyView.visibility = View.GONE
        tab.editor.requestFocus()
        persist()
        onCurrentChanged?.invoke(tab.file)
    }

    /** If a command in the terminal changed the file and the editor has no unsaved edits, reload it. */
    private fun reloadIfChangedOnDisk(tab: Tab) {
        val disk = try { tab.file.readText() } catch (e: Exception) { return }
        if (disk != tab.saved && tab.editor.text.toString() == tab.saved) {
            tab.editor.setText(disk)
            tab.saved = disk
        }
    }

    private fun closeFile(file: File) {
        val tab = tabs.firstOrNull { it.file.absolutePath == file.absolutePath } ?: return
        save(tab)
        holder.removeView(tab.editor)
        (tab.editor.colorScheme as? TextMateColorScheme)?.let { ThemeRegistry.getInstance().removeListener(it) }
        tab.editor.release()
        tabRow.removeView(tab.view)
        tabs.remove(tab)
        if (current === tab) {
            current = null
            val next = tabs.lastOrNull()
            if (next != null) {
                select(next)
            } else {
                refreshHome()
                emptyView.visibility = View.VISIBLE
                persist()
                onCurrentChanged?.invoke(null)
            }
        } else {
            persist()
        }
    }

    private fun persist() {
        Prefs.setOpen(activity, tabs.map { it.file.path }, current?.file?.path)
    }

    private fun save(tab: Tab) {
        val text = tab.editor.text.toString()
        if (text == tab.saved) return
        try {
            tab.file.writeText(text)
            tab.saved = text
        } catch (e: Exception) {
            toast("Could not save " + tab.file.name + ": " + e.message)
        }
    }

    fun saveAll() { tabs.forEach { save(it) } }

    /** Applies font size, tab width, word wrap and line numbers settings across all tabs. */
    fun applySettings() {
        val fontSize = Prefs.fontSize(activity)
        val tabWidth = Prefs.tabSize(activity)
        val wordWrap = Prefs.wordWrap(activity)
        val lineNumbers = Prefs.lineNumbers(activity)
        for (tab in tabs) {
            tab.editor.setTextSize(fontSize)
            tab.editor.tabWidth = tabWidth
            tab.editor.isWordwrap = wordWrap
            tab.editor.isLineNumberEnabled = lineNumbers
        }
    }

    /** After git or a command in the terminal changed files: show what is on disk in tabs without unsaved edits. */
    fun reloadFromDisk() { tabs.forEach { reloadIfChangedOnDisk(it) } }

    private fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
}
