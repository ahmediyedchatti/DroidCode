package com.shadowlord.codeide

import android.content.Context
import android.view.KeyCharacterMap
import android.view.KeyEvent
import io.github.rosemoe.sora.widget.CodeEditor

/** Sora's editor plus typing over closing brackets, pair deletion, tag closing, AltGr typing and VS Code shortcuts. */
class SmartEditor(context: Context, private val lang: String) : CodeEditor(context) {

    var onSaveShortcut: (() -> Unit)? = null

    init {
        CompletionStyle.install(this)
    }

    override fun commitText(text: CharSequence, applyAutoIndent: Boolean, applySymbolCompletion: Boolean) {
        if (text.length != 1 || !applySymbolCompletion || !isEditable || cursor.isSelected) {
            super.commitText(text, applyAutoIndent, applySymbolCompletion)
            return
        }
        val ch = text[0]
        val line = cursor.leftLine
        val col = cursor.leftColumn
        val current = getText().getLineString(line)

        if (ch == '>') {
            val tag = Typing.closingTag(current, col, lang)
            if (tag != null) {
                super.commitText(text, applyAutoIndent, false)
                getText().insert(line, col + 1, tag)
                setSelection(line, col + 1)
                return
            }
        }
        when (Typing.onType(current, col, ch, lang)) {
            Typing.SKIP -> setSelection(line, col + 1)
            Typing.PLAIN -> super.commitText(text, applyAutoIndent, false)
            else -> super.commitText(text, applyAutoIndent, applySymbolCompletion)
        }
    }

    override fun deleteText() {
        if (isEditable && !cursor.isSelected) {
            val line = cursor.leftLine
            val col = cursor.leftColumn
            if (Typing.deletesPair(getText().getLineString(line), col)) {
                getText().delete(line, col - 1, line, col + 1)
                return
            }
        }
        super.deleteText()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (typeAltGr(event)) return true
        if (EditorKeys.handle(this, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    /**
     * AltGr (the right Alt key) types \ @ # { [ ] } | ~ and more on AZERTY, QWERTZ and other layouts.
     * The library only types a key when no Alt is down, and AltGr counts as Alt, so those characters
     * never appeared. Here the character the layout gives for the key is typed directly.
     */
    private fun typeAltGr(event: KeyEvent): Boolean {
        if (!isEditable) return false
        if ((event.metaState and KeyEvent.META_ALT_RIGHT_ON) == 0 || event.isCtrlPressed) return false
        val code = event.unicodeChar // uses the event's own state, so AltGr + 8 gives \ on a French keyboard
        // 0 = types nothing. Accents that wait for the next letter (dead keys) are left to the library.
        if (code <= 0 || code == KeyCharacterMap.HEX_INPUT.code || code == KeyCharacterMap.PICKER_DIALOG_INPUT.code) return false
        commitText(String(Character.toChars(code))) // goes through commitText above, so { and [ close themselves too
        return true
    }

    /** Comments or uncomments the current line or the selected lines. */
    fun toggleComment() {
        if (!isEditable) return
        val style = Syntax.commentFor(lang) ?: return
        val (open, close) = style
        val first = cursor.leftLine
        var last = cursor.rightLine
        if (last > first && cursor.rightColumn == 0) last--
        val content = getText()
        val lines = (first..last).filter { content.getLineString(it).isNotBlank() }
        if (lines.isEmpty()) return
        val remove = lines.all { content.getLineString(it).trimStart().startsWith(open) }
        val column = lines.map { i -> content.getLineString(i).let { it.length - it.trimStart().length } }.minOrNull() ?: 0
        content.beginBatchEdit()
        for (i in lines) {
            val s = content.getLineString(i)
            val indent = s.length - s.trimStart().length
            if (remove) {
                if (close.isNotEmpty() && s.trimEnd().endsWith(close)) {
                    var from = s.trimEnd().length - close.length
                    if (from > 0 && s[from - 1] == ' ') from--
                    content.delete(i, from, i, s.trimEnd().length)
                }
                var end = indent + open.length
                if (end < s.length && s[end] == ' ') end++
                content.delete(i, indent, i, minOf(end, content.getColumnCount(i)))
            } else {
                if (close.isNotEmpty()) content.insert(i, content.getColumnCount(i), " $close")
                content.insert(i, column, "$open ")
            }
        }
        content.endBatchEdit()
    }
}
