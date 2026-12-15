package com.shadowlord.codeide

import io.github.rosemoe.sora.lang.completion.CompletionItem
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor

class JavaTestCompletionItem(
    label: String,
    desc: String,
    kind: CompletionItemKind,
    private val replaceLength: Int
) : CompletionItem(label, desc) {

    init {
        this.kind = kind
    }

    override fun performCompletion(editor: CodeEditor, text: Content, line: Int, column: Int) {
        val startCol = column - replaceLength
        text.replace(line, startCol, line, column, label.toString())
        editor.setSelection(line, startCol + label.length)
    }
}
