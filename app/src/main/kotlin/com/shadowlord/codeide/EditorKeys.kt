package com.shadowlord.codeide

import android.view.KeyEvent
import io.github.rosemoe.sora.widget.SelectionMovement
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion

/**
 * What was pressed, described by the characters on the person's own keyboard.
 *
 * Shortcuts are matched on the character a key types and not on its key code, so Ctrl+Z is the key
 * labelled Z on AZERTY and QWERTZ too. Alt means the left Alt key. The right one is AltGr, which types characters.
 */
internal class KeyChord(e: KeyEvent) {
    val code = e.keyCode
    val altGr = (e.metaState and KeyEvent.META_ALT_RIGHT_ON) != 0
    val alt = (e.metaState and KeyEvent.META_ALT_LEFT_ON) != 0
    val ctrl = e.isCtrlPressed
    val shift = e.isShiftPressed

    /** The character this key types, in lower case, whatever Ctrl and Alt are doing. Null if it types nothing. */
    val ch: Char? = run {
        val shiftOnly = e.metaState and (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON)
        val u = e.getUnicodeChar(shiftOnly)
        if (u in 1..0xFFFF) u.toChar().lowercaseChar() else null
    }
}

/**
 * VS Code shortcuts for [SmartEditor]:
 *
 * Ctrl+S save, Ctrl+Z undo, Ctrl+Shift+Z or Ctrl+Y redo, Ctrl+X/C/V/A, Ctrl+/ comment,
 * Ctrl+F find, Ctrl+H replace, F3 / Shift+F3 next / previous match, Ctrl+G go to line,
 * Ctrl+L select line, Ctrl+Shift+K delete line, Ctrl+Enter / Ctrl+Shift+Enter new line below / above,
 * Alt+Up / Alt+Down move line, Shift+Alt+Up / Down copy line, Ctrl+] / Ctrl+[ indent / outdent,
 * Ctrl+Backspace / Ctrl+Delete delete word, Ctrl+Space suggestions, Alt+Z word wrap,
 * Home goes to the first character of the line first.
 */
object EditorKeys {

    fun handle(ed: SmartEditor, e: KeyEvent): Boolean {
        val k = KeyChord(e)
        if (k.altGr) return false // AltGr types characters, see SmartEditor
        return when {
            k.ctrl && !k.alt -> ctrl(ed, k)
            k.alt && !k.ctrl -> alt(ed, k)
            !k.ctrl && !k.alt -> plain(ed, k)
            else -> false
        }
    }

    private fun ctrl(ed: SmartEditor, k: KeyChord): Boolean {
        val editable = ed.isEditable
        when (k.code) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (!k.shift || !editable) return false // Ctrl+Enter itself is done by the library
                newLineAbove(ed)
                return true
            }
            KeyEvent.KEYCODE_DEL -> { if (editable) deleteWord(ed, forward = false); return true }
            KeyEvent.KEYCODE_FORWARD_DEL -> { if (editable) deleteWord(ed, forward = true); return true }
            KeyEvent.KEYCODE_SPACE -> { suggest(ed); return true }
        }
        val c = k.ch ?: return false
        return when (c) {
            's' -> { ed.onSaveShortcut?.invoke(); true }
            'a' -> if (k.shift) false else { ed.selectAll(); true }
            'c' -> if (k.shift) false else { ed.copyText(); true }
            'x' -> if (k.shift) false else { if (editable) ed.cutText() else ed.copyText(); true }
            'v' -> if (k.shift) false else { if (editable) ed.pasteText(); true }
            'z' -> { if (editable) { if (k.shift) ed.redo() else ed.undo() }; true }
            'y' -> { if (editable) ed.redo(); true }
            'k' -> if (k.shift) { deleteLines(ed); true } else false
            'l' -> if (k.shift) false else { selectLine(ed); true }
            'g' -> if (k.shift) false else { EditorDialogs.goToLine(ed); true }
            'f' -> if (k.shift) false else { EditorDialogs.find(ed, replace = false); true }
            'h' -> if (k.shift) false else { EditorDialogs.find(ed, replace = true); true }
            '/' -> { ed.toggleComment(); true }
            ']' -> { if (editable) ed.indentLines(false); true }
            '[' -> { if (editable) ed.unindentSelection(); true }
            else -> false
        }
    }

    private fun alt(ed: SmartEditor, k: KeyChord): Boolean {
        when (k.code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val down = k.code == KeyEvent.KEYCODE_DPAD_DOWN
                if (k.shift) copyLines(ed, down) else moveLines(ed, down)
                return true
            }
        }
        if (k.ch == 'z' && !k.shift) {
            ed.isWordwrap = !ed.isWordwrap
            return true
        }
        return false
    }

    private fun plain(ed: SmartEditor, k: KeyChord): Boolean {
        when (k.code) {
            KeyEvent.KEYCODE_MOVE_HOME -> {
                if (k.shift) return false // extending a selection is done by the library
                val line = ed.cursor.leftLine
                val text = ed.getText().getLineString(line)
                val first = text.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) text.length else it }
                // First press: first character of the line. Pressed again: the very start.
                ed.setSelection(line, if (ed.cursor.leftColumn == first) 0 else first)
                ed.ensureSelectionVisible()
                return true
            }
            KeyEvent.KEYCODE_F3 -> {
                EditorDialogs.next(ed, forward = !k.shift)
                return true
            }
        }
        return false
    }

    // ---------------------------------------------------------------- line commands

    /** The lines the cursor or selection touches. A selection that ends at the very start of a line does not include it. */
    private fun lineRange(ed: SmartEditor): IntRange {
        val c = ed.cursor
        val first = c.leftLine
        var last = c.rightLine
        if (last > first && c.rightColumn == 0) last--
        return first..last
    }

    /** Puts the cursor or selection back after an edit, keeping it inside the text. */
    private fun restore(ed: SmartEditor, l1: Int, c1: Int, l2: Int, c2: Int, selected: Boolean) {
        val text = ed.getText()
        val a = l1.coerceIn(0, text.lineCount - 1)
        val b = l2.coerceIn(0, text.lineCount - 1)
        val ca = minOf(c1, text.getColumnCount(a))
        val cb = minOf(c2, text.getColumnCount(b))
        if (selected) ed.setSelectionRegion(a, ca, b, cb) else ed.setSelection(a, ca)
        ed.ensureSelectionVisible()
    }

    private fun deleteLines(ed: SmartEditor) {
        if (!ed.isEditable) return
        val text = ed.getText()
        val range = lineRange(ed)
        val first = range.first
        val last = range.last
        val column = ed.cursor.leftColumn
        text.beginBatchEdit()
        when {
            last + 1 < text.lineCount -> text.delete(first, 0, last + 1, 0)
            first > 0 -> text.delete(first - 1, text.getColumnCount(first - 1), last, text.getColumnCount(last))
            else -> text.delete(0, 0, last, text.getColumnCount(last))
        }
        text.endBatchEdit()
        restore(ed, first, column, first, column, selected = false)
    }

    private fun moveLines(ed: SmartEditor, down: Boolean) {
        if (!ed.isEditable) return
        val text = ed.getText()
        val range = lineRange(ed)
        val first = range.first
        val last = range.last
        if (if (down) last + 1 >= text.lineCount else first == 0) return
        val c = ed.cursor
        val selected = c.isSelected
        val l1 = c.leftLine
        val c1 = c.leftColumn
        val l2 = c.rightLine
        val c2 = c.rightColumn
        val sep = ed.lineSeparator.content
        text.beginBatchEdit()
        if (down) {
            // The line under the block jumps over it.
            val below = text.getLineString(last + 1)
            text.delete(last, text.getColumnCount(last), last + 1, text.getColumnCount(last + 1))
            text.insert(first, 0, below + sep)
        } else {
            // The line above the block jumps under it.
            val above = text.getLineString(first - 1)
            text.delete(first - 1, 0, first, 0)
            text.insert(last - 1, text.getColumnCount(last - 1), sep + above)
        }
        text.endBatchEdit()
        val d = if (down) 1 else -1
        restore(ed, l1 + d, c1, l2 + d, c2, selected)
    }

    private fun copyLines(ed: SmartEditor, down: Boolean) {
        if (!ed.isEditable) return
        val text = ed.getText()
        val range = lineRange(ed)
        val first = range.first
        val last = range.last
        val c = ed.cursor
        val selected = c.isSelected
        val l1 = c.leftLine
        val c1 = c.leftColumn
        val l2 = c.rightLine
        val c2 = c.rightColumn
        val sep = ed.lineSeparator.content
        val block = range.joinToString(sep) { text.getLineString(it) }
        text.insert(last, text.getColumnCount(last), sep + block)
        // Copy down: the cursor follows the copy. Copy up: it stays on the original, which is now the upper one.
        val d = if (down) last - first + 1 else 0
        restore(ed, l1 + d, c1, l2 + d, c2, selected)
    }

    private fun newLineAbove(ed: SmartEditor) {
        val text = ed.getText()
        val line = ed.cursor.leftLine
        val indent = text.getLineString(line).takeWhile { it == ' ' || it == '\t' }
        text.insert(line, 0, indent + ed.lineSeparator.content)
        ed.setSelection(line, indent.length)
        ed.ensureSelectionVisible()
    }

    private fun selectLine(ed: SmartEditor) {
        val text = ed.getText()
        val start = ed.cursor.leftLine
        val end = ed.cursor.rightLine + 1 // pressed again, it takes one more line
        if (end < text.lineCount) {
            ed.setSelectionRegion(start, 0, end, 0)
        } else {
            val last = text.lineCount - 1
            ed.setSelectionRegion(start, 0, last, text.getColumnCount(last))
        }
        ed.ensureSelectionVisible()
    }

    private fun deleteWord(ed: SmartEditor, forward: Boolean) {
        if (!ed.cursor.isSelected) {
            val move = if (forward) SelectionMovement.NEXT_WORD_BOUNDARY else SelectionMovement.PREVIOUS_WORD_BOUNDARY
            ed.moveOrExtendSelection(move, true)
        }
        ed.deleteText()
    }

    private fun suggest(ed: SmartEditor) {
        if (ed.isEditable) ed.getComponent(EditorAutoCompletion::class.java).requireCompletion()
    }
}
