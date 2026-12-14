package com.shadowlord.codeide

import android.view.KeyEvent

/**
 * Shortcuts that work anywhere in the app, not only in the editor. Call [handle] from the activity's
 * onKeyDown: keys the editor does not use reach it from there. The terminal keeps all its keys for the shell.
 *
 * Ctrl+B sidebar, Ctrl+J terminal panel, Ctrl+N new file, F5 run.
 * An action left out (null) means its key does nothing.
 */
object AppShortcuts {

    class Actions(
        val toggleSidebar: (() -> Unit)? = null,
        val togglePanel: (() -> Unit)? = null,
        val newFile: (() -> Unit)? = null,
        val run: (() -> Unit)? = null,
    )

    fun handle(e: KeyEvent, actions: Actions): Boolean {
        val k = KeyChord(e)
        if (k.altGr || k.alt) return false
        val action: (() -> Unit)? = when {
            k.code == KeyEvent.KEYCODE_F5 && !k.ctrl && !k.shift -> actions.run
            k.ctrl && !k.shift && k.ch == 'b' -> actions.toggleSidebar
            k.ctrl && !k.shift && k.ch == 'j' -> actions.togglePanel
            k.ctrl && !k.shift && k.ch == 'n' -> actions.newFile
            else -> null
        }
        if (action == null) return false
        if (e.repeatCount == 0) action() // a held key must not toggle back and forth
        return true
    }
}
