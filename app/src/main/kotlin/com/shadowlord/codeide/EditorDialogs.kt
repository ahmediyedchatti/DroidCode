package com.shadowlord.codeide

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import io.github.rosemoe.sora.widget.EditorSearcher

/** Ctrl+F find, Ctrl+H replace, F3 next match, Ctrl+G go to line. Matching ignores upper and lower case. */
object EditorDialogs {

    private var lastQuery = ""

    /** The dialog stays open while you step through matches; the matches are also marked in the text. */
    fun find(ed: SmartEditor, replace: Boolean) {
        val ctx = ed.context
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val query = EditText(ctx).apply {
            hint = "Find"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(selectedWord(ed) ?: lastQuery)
            setSelection(text.length)
        }
        val with = EditText(ctx).apply {
            hint = "Replace with"
            setSingleLine()
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(query)
            if (replace) addView(with)
        }
        val builder = AlertDialog.Builder(ctx).setTitle(if (replace) "Replace" else "Find").setView(box)
        if (replace) {
            builder.setPositiveButton("Replace", null).setNeutralButton("Replace all", null)
        } else {
            builder.setPositiveButton("Next", null).setNeutralButton("Previous", null)
        }
        val dialog = builder.setNegativeButton("Close", null).create()

        fun mark() {
            lastQuery = query.text.toString()
            if (lastQuery.isEmpty()) ed.searcher.stopSearch()
            else ed.searcher.search(lastQuery, EditorSearcher.SearchOptions(true, false))
        }
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = mark()
        })
        query.setOnEditorActionListener { _, _, _ -> next(ed, true); true }
        dialog.setOnDismissListener { ed.searcher.stopSearch() }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        // Set after show() so the buttons do not close the dialog.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (replace) replaceCurrent(ed, with.text.toString()) else next(ed, true)
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (replace) replaceAll(ed, with.text.toString()) else next(ed, false)
        }
        query.requestFocus()
        mark()
    }

    /** Selects the next (or previous) match of the last search, wrapping around. Opens Find if there was none. */
    fun next(ed: SmartEditor, forward: Boolean) {
        if (lastQuery.isEmpty()) {
            find(ed, replace = false)
            return
        }
        val text = ed.getText()
        val doc = text.toString()
        val c = ed.cursor
        var i: Int
        if (forward) {
            val from = text.getCharIndex(c.rightLine, c.rightColumn)
            i = doc.indexOf(lastQuery, from, ignoreCase = true)
            if (i < 0) i = doc.indexOf(lastQuery, 0, ignoreCase = true)
        } else {
            val from = text.getCharIndex(c.leftLine, c.leftColumn) - 1
            i = if (from >= 0) doc.lastIndexOf(lastQuery, from, ignoreCase = true) else -1
            if (i < 0) i = doc.lastIndexOf(lastQuery, doc.length, ignoreCase = true)
        }
        if (i < 0) {
            toast(ed, "No matches")
            return
        }
        val a = text.indexer.getCharPosition(i)
        val b = text.indexer.getCharPosition(i + lastQuery.length)
        ed.setSelectionRegion(a.line, a.column, b.line, b.column)
        ed.ensureSelectionVisible()
    }

    /** Replaces the selected match, then moves on to the next one. If the selection is not a match it just moves on. */
    private fun replaceCurrent(ed: SmartEditor, with: String) {
        if (!ed.isEditable || lastQuery.isEmpty()) return
        val text = ed.getText()
        val c = ed.cursor
        if (c.isSelected) {
            val a = text.getCharIndex(c.leftLine, c.leftColumn)
            val b = text.getCharIndex(c.rightLine, c.rightColumn)
            if (b - a == lastQuery.length && text.subSequence(a, b).toString().equals(lastQuery, ignoreCase = true)) {
                text.replace(a, b, with)
                val end = text.indexer.getCharPosition(a + with.length)
                ed.setSelection(end.line, end.column)
            }
        }
        next(ed, true)
    }

    private fun replaceAll(ed: SmartEditor, with: String) {
        if (!ed.isEditable || lastQuery.isEmpty()) return
        val text = ed.getText()
        val doc = text.toString()
        val starts = ArrayList<Int>()
        var i = doc.indexOf(lastQuery, 0, ignoreCase = true)
        while (i >= 0) {
            starts.add(i)
            i = doc.indexOf(lastQuery, i + lastQuery.length, ignoreCase = true)
        }
        if (starts.isEmpty()) {
            toast(ed, "No matches")
            return
        }
        // From the end, so the positions still to do do not move. One undo brings everything back.
        text.beginBatchEdit()
        for (s in starts.asReversed()) text.replace(s, s + lastQuery.length, with)
        text.endBatchEdit()
        toast(ed, "${starts.size} replaced")
    }

    fun goToLine(ed: SmartEditor) {
        val ctx = ed.context
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val total = ed.getText().lineCount
        val input = EditText(ctx).apply {
            hint = "1 to $total"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
        }
        val box = LinearLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val dialog = AlertDialog.Builder(ctx)
            .setTitle("Go to line")
            .setView(box)
            .setPositiveButton("Go") { _, _ ->
                val n = input.text.toString().toIntOrNull() ?: return@setPositiveButton
                val line = (n - 1).coerceIn(0, total - 1)
                ed.setSelection(line, 0)
                ed.ensureSelectionVisible()
            }
            .setNegativeButton("Cancel", null)
            .create()
        input.setOnEditorActionListener { _, _, _ ->
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            true
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    /** The selected text if it is a short single line: it becomes the search text. */
    private fun selectedWord(ed: SmartEditor): String? {
        val c = ed.cursor
        if (!c.isSelected || c.leftLine != c.rightLine) return null
        val text = ed.getText()
        val a = text.getCharIndex(c.leftLine, c.leftColumn)
        val b = text.getCharIndex(c.rightLine, c.rightColumn)
        return if (b - a in 1..100) text.subSequence(a, b).toString() else null
    }

    private fun toast(ed: SmartEditor, message: String) {
        Toast.makeText(ed.context, message, Toast.LENGTH_SHORT).show()
    }
}
