package com.shadowlord.codeide

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * Pick a language, then a starter or framework, name it and say where it goes.
 * [onCreate] gets the template, the name, whether its tick box (TypeScript ...) is on, and the folder that will hold the project.
 * Projects can only go inside [home], the Linux home, because the generators run in Linux.
 */
class NewProjectDialog(
    private val activity: Activity,
    private val tablet: Boolean,
    private val home: File,
    startIn: File,
    private val onCreate: (ProjectTemplate, String, Boolean, File) -> Unit,
) {
    private var language = ProjectTemplates.LANGUAGES.first()
    private var template: ProjectTemplate = ProjectTemplates.forLanguage(language).first()
    private var parent: File = startIn
    private var nameEdited = false
    private var settingName = false

    private lateinit var dialog: Dialog
    private lateinit var chips: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var note: TextView
    private lateinit var option: CheckBox
    private lateinit var name: EditText
    private lateinit var location: TextView
    private lateinit var errorText: TextView

    fun show() {
        val a = activity
        val body = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(8))
        }
        body.addView(TextView(a).apply {
            text = "New project"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))

        chips = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
            setPadding(0, a.dp(12), 0, a.dp(8))
        }, lp(MATCH, WRAP))

        list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list, lp(MATCH, WRAP))

        note = TextView(a).apply {
            textSize = 12f
            setTextColor(Ui.DIM)
            setPadding(0, a.dp(4), 0, a.dp(4))
        }
        body.addView(note, lp(MATCH, WRAP))

        option = CheckBox(a).apply {
            textSize = 14f
            setTextColor(Ui.TEXT)
            buttonTintList = ColorStateList.valueOf(Ui.ACCENT)
        }
        body.addView(option, lp(MATCH, WRAP))

        body.addView(label("Name"), lp(MATCH, WRAP).apply { topMargin = a.dp(10) })
        name = EditText(a).apply {
            setSingleLine()
            textSize = 14f
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
            hint = "my-app"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!settingName) nameEdited = true
                    errorText.visibility = View.GONE
                }
            })
        }
        body.addView(name, lp(MATCH, WRAP))

        val where = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, a.dp(6), 0, 0)
        }
        location = TextView(a).apply {
            textSize = 13f
            setTextColor(Ui.TEXT)
            maxLines = 2
        }
        where.addView(location, lp(0, WRAP, 1f))
        where.addView(pill("Change", false) { pickLocation() }, lp(WRAP, a.dp(32)).apply { leftMargin = a.dp(8) })
        body.addView(where, lp(MATCH, WRAP))

        errorText = TextView(a).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#F14C4C"))
            setPadding(0, a.dp(6), 0, 0)
            visibility = View.GONE
        }
        body.addView(errorText, lp(MATCH, WRAP))

        val buttons = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(12))
        }
        buttons.addView(pill("Cancel", false) { dialog.dismiss() }, lp(WRAP, a.dp(36)))
        buttons.addView(pill("Create", true) { create() }, lp(WRAP, a.dp(36)).apply { leftMargin = a.dp(8) })

        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(a).apply { addView(body) }, lp(MATCH, 0, 1f))
        root.addView(a.divider(), lp(MATCH, 1))
        root.addView(buttons, lp(MATCH, WRAP))

        dialog = Dialog(a).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(root)
            window?.setBackgroundDrawable(a.rounded(Ui.BG, 14))
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        renderChips()
        select(template)
        updateLocation()
        setName(suggest())
        dialog.show()
        val metrics = a.resources.displayMetrics
        val width = if (tablet) a.dp(560) else (metrics.widthPixels * 0.94f).toInt()
        dialog.window?.setLayout(width, (metrics.heightPixels * 0.86f).toInt())
    }

    // ---------------------------------------------------------------- parts

    private fun renderChips() {
        chips.removeAllViews()
        for (lang in ProjectTemplates.LANGUAGES) {
            val chip = pill(lang, lang == language) {
                language = lang
                renderChips()
                select(ProjectTemplates.forLanguage(lang).first())
            }
            chips.addView(chip, lp(WRAP, activity.dp(34)).apply { rightMargin = activity.dp(8) })
        }
    }

    private fun select(t: ProjectTemplate) {
        template = t
        list.removeAllViews()
        for (candidate in ProjectTemplates.forLanguage(language)) {
            list.addView(row(candidate), lp(MATCH, WRAP).apply { bottomMargin = activity.dp(8) })
        }
        option.visibility = if (t.option != null) View.VISIBLE else View.GONE
        option.text = t.option ?: ""
        option.isChecked = false
        val plan = t.plan("x", false)
        note.text = buildString {
            if (t.heavy) append("A big framework: the install and the first build can take a long time on a phone and need a few hundred MB. ")
            append(
                when {
                    !plan.createsFolder -> "Made by the framework's own generator in the terminal, so it needs internet."
                    plan.command != null -> "Written by the app, then a short setup runs in the terminal (needs internet)."
                    else -> "Written by the app straight away. Press Run to start it."
                },
            )
        }
    }

    private fun row(t: ProjectTemplate): View {
        val a = activity
        val selected = t === template
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
            background = if (selected) a.card(Ui.SIDE, Ui.ACCENT, 2, 12) else a.card(Ui.SIDE, Ui.BORDER, 1, 12)
            setOnClickListener { if (t !== template) select(t) }
        }
        val text = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        text.addView(TextView(a).apply {
            this.text = t.name
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))
        text.addView(TextView(a).apply {
            this.text = t.description
            textSize = 12f
            setTextColor(Ui.DIM)
        }, lp(MATCH, WRAP))
        card.addView(text, lp(0, WRAP, 1f))
        if (t.heavy) {
            card.addView(TextView(a).apply {
                this.text = "Slow"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Ui.TEXT)
                setPadding(a.dp(8), a.dp(2), a.dp(8), a.dp(2))
                background = a.rounded(Ui.KEY, 8)
            }, lp(WRAP, WRAP).apply { leftMargin = a.dp(8) })
        }
        return card
    }

    private fun pickLocation() {
        FolderPicker.show(activity, parent, bound = home, title = "Create in") {
            parent = it
            updateLocation()
            if (!nameEdited) setName(suggest())
        }
    }

    private fun updateLocation() {
        val shown = if (parent.path == home.path || parent.path.startsWith(home.path + "/")) "~" + parent.path.removePrefix(home.path) else parent.path
        location.text = "Create in  $shown"
    }

    /** The first of my-app, my-app-2, ... that does not exist yet in the chosen folder. */
    private fun suggest(): String {
        var candidate = "my-app"
        var n = 2
        while (File(parent, candidate).exists() && n < 100) candidate = "my-app-" + n++
        return candidate
    }

    private fun setName(value: String) {
        settingName = true
        name.setText(value)
        name.setSelection(value.length)
        settingName = false
    }

    private fun create() {
        val chosen = name.text.toString().trim()
        val problem = ProjectTemplates.checkName(chosen, parent)
        if (problem != null) {
            errorText.text = problem
            errorText.visibility = View.VISIBLE
            return
        }
        dialog.dismiss()
        onCreate(template, chosen, option.visibility == View.VISIBLE && option.isChecked, parent)
    }

    private fun label(text: String) = TextView(activity).apply {
        this.text = text
        textSize = 12f
        setTextColor(Ui.DIM)
    }

    private fun pill(label: String, filled: Boolean, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setPadding(activity.dp(14), 0, activity.dp(14), 0)
        setTextColor(if (filled) Ui.contrastOn(Ui.ACCENT) else Ui.TEXT)
        background = activity.rounded(if (filled) Ui.ACCENT else Ui.KEY, 8)
        setOnClickListener { onClick() }
    }
}
