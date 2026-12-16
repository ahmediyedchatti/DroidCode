package com.shadowlord.codeide

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.shadowlord.codeide.git.GitAccount
import com.shadowlord.codeide.git.GitHubApi

class SettingsDialog(
    private val activity: Activity,
    private val tablet: Boolean,
    private val onEditLayout: () -> Unit,
    private val onSettingsSaved: () -> Unit,
) : Dialog(activity) {

    private var activeCategory = 0
    private val categoryPages = ArrayList<View>()
    private val categoryTabs = ArrayList<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawableResource(android.R.color.transparent)

        fun dp(v: Int): Int = activity.dp(v)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.card(Ui.SIDE, Ui.BORDER, 1, 16)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        // Header
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(activity).apply {
            text = "Settings"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(0, WRAP, 1f))

        val editLayoutBtn = TextView(activity).apply {
            text = "📐 Edit Layout"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.ACCENT)
            background = activity.rounded(Ui.BG, 6)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                dismiss()
                onEditLayout()
            }
        }
        headerRow.addView(editLayoutBtn, lp(WRAP, WRAP))
        root.addView(headerRow, lp(MATCH, WRAP).apply { bottomMargin = dp(14) })

        // Tab Bar (Appearance, Editor, Git & GitHub, Linux & Shell)
        val tabTitles = listOf("Appearance", "Editor", "Git & GitHub", "Linux & Shell")
        val tabRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val tabScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow, FrameLayout.LayoutParams(WRAP, MATCH))
        }

        for (i in tabTitles.indices) {
            val tabView = TextView(activity).apply {
                text = tabTitles[i]
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { selectCategory(i) }
            }
            categoryTabs.add(tabView)
            tabRow.addView(tabView, lp(WRAP, WRAP).apply { rightMargin = dp(4) })
        }
        root.addView(tabScroll, lp(MATCH, WRAP).apply { bottomMargin = dp(16) })

        val container = FrameLayout(activity)

        // ---------------- PAGE 0: APPEARANCE ----------------
        val appearancePage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        appearancePage.addView(sectionHeader("APPEARANCE & THEME"))

        val themes = listOf(
            "Darcula (Dark)" to "darcula",
            "Nord (Dark)" to "nord",
            "Monokai (Dark)" to "monokai",
            "GitHub Light" to "github-light",
            "VS 2019 (Dark)" to "vs2019",
            "Eclipse (Light)" to "eclipse"
        )
        val themeSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, themes.map { it.first })
            val current = Prefs.theme(activity)
            val idx = themes.indexOfFirst { it.second == current }.coerceAtLeast(0)
            setSelection(idx)
        }
        appearancePage.addView(fieldLabel("Color Theme"))
        appearancePage.addView(themeSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(16) })
        categoryPages.add(appearancePage)
        container.addView(appearancePage, FrameLayout.LayoutParams(MATCH, WRAP))

        // ---------------- PAGE 1: EDITOR ----------------
        val editorPage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        editorPage.addView(sectionHeader("EDITOR CONFIGURATION"))

        val fontSizeSpinner = Spinner(activity).apply {
            val sizes = listOf("12 sp", "14 sp", "16 sp", "18 sp", "20 sp")
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, sizes)
            val currentSize = Prefs.fontSize(activity).toInt()
            val idx = when (currentSize) {
                12 -> 0
                16 -> 2
                18 -> 3
                20 -> 4
                else -> 1
            }
            setSelection(idx)
        }
        editorPage.addView(fieldLabel("Font Size"))
        editorPage.addView(fontSizeSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(12) })

        val tabSizeSpinner = Spinner(activity).apply {
            val tabs = listOf("2 Spaces", "4 Spaces", "8 Spaces")
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, tabs)
            val currentTab = Prefs.tabSize(activity)
            val idx = when (currentTab) {
                2 -> 0
                8 -> 2
                else -> 1
            }
            setSelection(idx)
        }
        editorPage.addView(fieldLabel("Tab Size"))
        editorPage.addView(tabSizeSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(12) })

        val wordWrapCheck = CheckBox(activity).apply {
            text = "Word Wrap text lines"
            setTextColor(Ui.TEXT)
            isChecked = Prefs.wordWrap(activity)
        }
        editorPage.addView(wordWrapCheck, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })

        val lineNumbersCheck = CheckBox(activity).apply {
            text = "Show Line Numbers"
            setTextColor(Ui.TEXT)
            isChecked = Prefs.lineNumbers(activity)
        }
        editorPage.addView(lineNumbersCheck, lp(MATCH, WRAP).apply { bottomMargin = dp(16) })
        categoryPages.add(editorPage)
        container.addView(editorPage, FrameLayout.LayoutParams(MATCH, WRAP))

        // ---------------- PAGE 2: GIT & GITHUB ----------------
        val gitPage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        gitPage.addView(sectionHeader("GIT & GITHUB INTEGRATION"))

        val connectGithubBtn = TextView(activity).apply {
            text = if (GitAccount.signedIn(activity)) "✓ Linked to GitHub (${GitAccount.login(activity)})" else "Open GitHub in Browser (Generate Token)"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.contrastOn(Ui.ACCENT))
            background = activity.rounded(if (GitAccount.signedIn(activity)) Ui.GREEN else Ui.ACCENT, 8)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            gravity = Gravity.CENTER
            setOnClickListener {
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/tokens/new?scopes=repo&description=DroidCode")))
                } catch (_: Exception) {
                    Toast.makeText(activity, "Open github.com in browser", Toast.LENGTH_SHORT).show()
                }
            }
        }
        gitPage.addView(connectGithubBtn, lp(MATCH, WRAP).apply { bottomMargin = dp(12) })

        val tokenStatusLabel = TextView(activity).apply {
            textSize = 12f
            setTextColor(if (GitAccount.signedIn(activity)) Ui.GREEN else Ui.DIM)
            text = if (GitAccount.signedIn(activity)) "Status: Linked as ${GitAccount.login(activity)}" else "Status: Not linked"
        }

        val tokenInput = EditText(activity).apply {
            hint = if (GitAccount.signedIn(activity)) "•••••••••••••••• (Account Linked)" else "Paste token here (ghp_...)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            isLongClickable = false
            setTextIsSelectable(false)
            customSelectionActionModeCallback = object : android.view.ActionMode.Callback {
                override fun onCreateActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                override fun onPrepareActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                override fun onActionItemClicked(mode: android.view.ActionMode?, item: android.view.MenuItem?) = false
                override fun onDestroyActionMode(mode: android.view.ActionMode?) {}
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                customInsertionActionModeCallback = object : android.view.ActionMode.Callback {
                    override fun onCreateActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                    override fun onPrepareActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                    override fun onActionItemClicked(mode: android.view.ActionMode?, item: android.view.MenuItem?) = false
                    override fun onDestroyActionMode(mode: android.view.ActionMode?) {}
                }
            }
            setSingleLine()
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
            background = activity.rounded(Ui.BG, 8)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        gitPage.addView(fieldLabel("GitHub Personal Access Token"))
        gitPage.addView(tokenInput, lp(MATCH, WRAP).apply { bottomMargin = dp(12) })

        val linkBtn = TextView(activity).apply {
            text = if (GitAccount.signedIn(activity)) "Update Linked Token" else "Link GitHub Account"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.contrastOn(Ui.ACCENT))
            background = activity.rounded(Ui.ACCENT, 8)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            gravity = Gravity.CENTER
            setOnClickListener {
                val token = tokenInput.text.toString().trim()
                if (token.isEmpty()) {
                    tokenInput.error = "Paste your GitHub token"
                    return@setOnClickListener
                }
                tokenStatusLabel.text = "Verifying token..."
                tokenStatusLabel.setTextColor(Ui.DIM)
                Thread {
                    val result = GitHubApi.user(token)
                    activity.runOnUiThread {
                        val user = result.value
                        if (user != null) {
                            GitAccount.save(activity, token, user)
                            tokenInput.setText("")
                            tokenInput.hint = "•••••••••••••••• (Account Linked)"
                            tokenStatusLabel.text = "✓ Linked as ${user.login}"
                            tokenStatusLabel.setTextColor(Ui.GREEN)
                            connectGithubBtn.text = "✓ Linked to GitHub (${user.login})"
                            connectGithubBtn.background = activity.rounded(Ui.GREEN, 8)
                            Toast.makeText(activity, "GitHub account linked!", Toast.LENGTH_SHORT).show()
                        } else {
                            tokenStatusLabel.text = result.error ?: "Invalid token"
                            tokenStatusLabel.setTextColor(android.graphics.Color.RED)
                        }
                    }
                }.start()
            }
        }
        gitPage.addView(linkBtn, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        gitPage.addView(tokenStatusLabel, lp(MATCH, WRAP).apply { bottomMargin = dp(20) })
        categoryPages.add(gitPage)
        container.addView(gitPage, FrameLayout.LayoutParams(MATCH, WRAP))

        // ---------------- PAGE 3: LINUX & SHELL ----------------
        val linuxPage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        linuxPage.addView(sectionHeader("LINUX ENVIRONMENT & SHELL"))

        val distros = Catalog.all.map { it.name to it.id }
        val distroSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, distros.map { it.first })
            val currentDistro = Prefs.distro(activity)
            val idx = distros.indexOfFirst { it.second == currentDistro }.coerceAtLeast(0)
            setSelection(idx)
        }
        linuxPage.addView(fieldLabel("Linux Distribution"))
        linuxPage.addView(distroSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(12) })

        val shells = listOf("Bash (/bin/bash)", "Zsh (/bin/zsh)", "Fish (/usr/bin/fish)", "Sh (/bin/sh)")
        val shellSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, shells)
            val currentShell = Prefs.shell(activity)
            val idx = when {
                "zsh" in currentShell -> 1
                "fish" in currentShell -> 2
                "sh" in currentShell && !currentShell.contains("bash") -> 3
                else -> 0
            }
            setSelection(idx)
        }
        linuxPage.addView(fieldLabel("Default Terminal Shell"))
        linuxPage.addView(shellSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(12) })

        val starshipPresets = listOf("Classic DroidCode", "Minimalist", "Tokyo Night", "Gruvbox", "Catppuccin")
        val starshipSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, starshipPresets)
            val currentPreset = Prefs.starshipPreset(activity)
            val idx = when (currentPreset) {
                "minimal" -> 1
                "tokyo" -> 2
                "gruvbox" -> 3
                "catppuccin" -> 4
                else -> 0
            }
            setSelection(idx)
        }
        linuxPage.addView(fieldLabel("Starship Prompt Preset"))
        linuxPage.addView(starshipSpinner, lp(MATCH, dp(44)).apply { bottomMargin = dp(20) })
        categoryPages.add(linuxPage)
        container.addView(linuxPage, FrameLayout.LayoutParams(MATCH, WRAP))

        selectCategory(0)

        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(container, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(scroll, lp(MATCH, 0, 1f))

        // Save / Cancel Action Bar
        val buttonsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val cancelBtn = TextView(activity).apply {
            text = "Cancel"
            textSize = 14f
            setTextColor(Ui.DIM)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { dismiss() }
        }

        val saveBtn = TextView(activity).apply {
            text = "Save Settings"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.contrastOn(Ui.ACCENT))
            background = activity.rounded(Ui.ACCENT, 8)
            setPadding(dp(20), dp(10), dp(20), dp(10))
            setOnClickListener {
                // Appearance
                val selectedTheme = themes[themeSpinner.selectedItemPosition].second
                Prefs.setTheme(activity, selectedTheme)

                // Editor
                val sizeVal = when (fontSizeSpinner.selectedItemPosition) {
                    0 -> 12f
                    2 -> 16f
                    3 -> 18f
                    4 -> 20f
                    else -> 14f
                }
                Prefs.setFontSize(activity, sizeVal)

                val tabVal = when (tabSizeSpinner.selectedItemPosition) {
                    0 -> 2
                    2 -> 8
                    else -> 4
                }
                Prefs.setTabSize(activity, tabVal)
                Prefs.setWordWrap(activity, wordWrapCheck.isChecked)
                Prefs.setLineNumbers(activity, lineNumbersCheck.isChecked)

                // Linux
                val selectedDistroId = distros.getOrNull(distroSpinner.selectedItemPosition)?.second
                if (selectedDistroId != null) Prefs.setDistro(activity, selectedDistroId)

                val selectedShell = when (shellSpinner.selectedItemPosition) {
                    1 -> "/bin/zsh"
                    2 -> "/usr/bin/fish"
                    3 -> "/bin/sh"
                    else -> "/bin/bash"
                }
                Prefs.setShell(activity, selectedShell)

                val selectedPreset = when (starshipSpinner.selectedItemPosition) {
                    1 -> "minimal"
                    2 -> "tokyo"
                    3 -> "gruvbox"
                    4 -> "catppuccin"
                    else -> "default"
                }
                Prefs.setStarshipPreset(activity, selectedPreset)

                dismiss()
                onSettingsSaved()
            }
        }

        buttonsRow.addView(cancelBtn, lp(WRAP, WRAP).apply { rightMargin = dp(8) })
        buttonsRow.addView(saveBtn, lp(WRAP, WRAP))
        root.addView(buttonsRow, lp(MATCH, WRAP).apply { topMargin = dp(12) })

        setContentView(root)

        val width = if (tablet) dp(540) else (activity.resources.displayMetrics.widthPixels * 0.92).toInt()
        val height = (activity.resources.displayMetrics.heightPixels * 0.88).toInt()
        window?.setLayout(width, height)
    }

    private fun selectCategory(index: Int) {
        activeCategory = index
        for (i in categoryPages.indices) {
            val selected = i == index
            categoryPages[i].visibility = if (selected) View.VISIBLE else View.GONE
            categoryTabs[i].setTextColor(if (selected) Ui.STRONG else Ui.DIM)
            categoryTabs[i].background = if (selected) activity.rounded(Ui.BG, 8) else null
        }
    }

    private fun sectionHeader(title: String) = TextView(activity).apply {
        text = title
        textSize = 11f
        letterSpacing = 0.1f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Ui.ACCENT)
        setPadding(0, activity.dp(8), 0, activity.dp(8))
    }

    private fun fieldLabel(text: String) = TextView(activity).apply {
        this.text = text
        textSize = 13f
        setTextColor(Ui.TEXT)
        setPadding(0, 0, 0, activity.dp(4))
    }
}
