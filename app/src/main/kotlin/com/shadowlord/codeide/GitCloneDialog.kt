package com.shadowlord.codeide

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class GitCloneDialog(
    private val activity: Activity,
    private val tablet: Boolean,
    private val onClone: (url: String, dirName: String) -> Unit,
) : Dialog(activity) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawableResource(android.R.color.transparent)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.card(Ui.SIDE, Ui.BORDER, 1, 16)
            setPadding(activity.dp(20), activity.dp(20), activity.dp(20), activity.dp(20))
        }

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(TextView(activity).apply {
            text = "Clone Repository from GitHub"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP).apply { bottomMargin = activity.dp(16) })

        val urlInput = EditText(activity).apply {
            hint = "https://github.com/owner/repo.git or owner/repo"
            setSingleLine()
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
            background = activity.rounded(Ui.BG, 8)
            setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
        }
        content.addView(fieldLabel("GitHub Repository URL or owner/repo"))
        content.addView(urlInput, lp(MATCH, WRAP).apply { bottomMargin = activity.dp(12) })

        val nameInput = EditText(activity).apply {
            hint = "folder name"
            setSingleLine()
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
            background = activity.rounded(Ui.BG, 8)
            setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
        }
        content.addView(fieldLabel("Local Directory Name"))
        content.addView(nameInput, lp(MATCH, WRAP).apply { bottomMargin = activity.dp(20) })

        urlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val input = s.toString().trim()
                if (input.isNotEmpty() && nameInput.text.isEmpty()) {
                    val extractedName = input.substringAfterLast('/').removeSuffix(".git")
                    nameInput.setText(extractedName)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        val buttonsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val cancelBtn = TextView(activity).apply {
            text = "Cancel"
            textSize = 14f
            setTextColor(Ui.DIM)
            setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(10))
            setOnClickListener { dismiss() }
        }

        val cloneBtn = TextView(activity).apply {
            text = "Clone Project"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.contrastOn(Ui.ACCENT))
            background = activity.rounded(Ui.ACCENT, 8)
            setPadding(activity.dp(20), activity.dp(10), activity.dp(20), activity.dp(10))
            setOnClickListener {
                val rawUrl = urlInput.text.toString().trim()
                val dirName = nameInput.text.toString().trim()

                if (rawUrl.isEmpty()) {
                    urlInput.error = "Enter a GitHub URL or owner/repo"
                    return@setOnClickListener
                }

                val fullUrl = when {
                    rawUrl.startsWith("http://") || rawUrl.startsWith("https://") || rawUrl.startsWith("git@") -> rawUrl
                    rawUrl.contains("/") -> "https://github.com/$rawUrl.git"
                    else -> "https://github.com/$rawUrl.git"
                }

                val finalDirName = dirName.ifEmpty { fullUrl.substringAfterLast('/').removeSuffix(".git") }

                dismiss()
                onClone(fullUrl, finalDirName)
            }
        }

        buttonsRow.addView(cancelBtn, lp(WRAP, WRAP).apply { rightMargin = activity.dp(8) })
        buttonsRow.addView(cloneBtn, lp(WRAP, WRAP))
        content.addView(buttonsRow, lp(MATCH, WRAP))

        val scroll = ScrollView(activity).apply { isFillViewport = true }
        scroll.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(scroll, lp(MATCH, 0, 1f))

        setContentView(root)

        val width = if (tablet) activity.dp(460) else (activity.resources.displayMetrics.widthPixels * 0.90).toInt()
        window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun fieldLabel(text: String) = TextView(activity).apply {
        this.text = text
        textSize = 13f
        setTextColor(Ui.TEXT)
        setPadding(0, 0, 0, activity.dp(4))
    }
}
