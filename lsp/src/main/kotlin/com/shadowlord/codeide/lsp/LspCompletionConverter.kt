package com.shadowlord.codeide.lsp

import io.github.rosemoe.sora.lang.completion.CompletionItem
import io.github.rosemoe.sora.lang.completion.CompletionItemKind as SoraKind
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor
import org.eclipse.lsp4j.CompletionItem as LspItem
import org.eclipse.lsp4j.CompletionItemKind as LspKind

object LspCompletionConverter {

    class LspSoraCompletionItem(
        label: String,
        desc: String,
        kind: SoraKind,
        private val replaceLength: Int,
        private val insertText: String,
        val score: Int = 500
    ) : CompletionItem(label, desc) {

        init {
            this.kind = kind
        }

        override fun performCompletion(editor: CodeEditor, text: Content, line: Int, column: Int) {
            val startCol = (column - replaceLength).coerceAtLeast(0)
            text.replace(line, startCol, line, column, insertText)
            if (insertText.endsWith("()")) {
                editor.setSelection(line, startCol + (insertText.length - 1))
            } else {
                editor.setSelection(line, startCol + insertText.length)
            }
        }
    }

    fun convert(lspItem: LspItem, prefixLength: Int): CompletionItem {
        val label = lspItem.label
        val detail = lspItem.detail ?: lspItem.kind?.name ?: "lsp"
        val kind = mapKind(lspItem.kind)

        val insertText = when {
            lspItem.textEdit != null -> lspItem.textEdit.left?.newText ?: lspItem.textEdit.right?.newText ?: label
            !lspItem.insertText.isNullOrEmpty() -> lspItem.insertText
            else -> label
        }

        return LspSoraCompletionItem(
            label = label,
            desc = detail,
            kind = kind,
            replaceLength = prefixLength,
            insertText = insertText
        )
    }

    private fun mapKind(kind: LspKind?): SoraKind {
        if (kind == null) return SoraKind.Keyword
        return when (kind) {
            LspKind.Method, LspKind.Function, LspKind.Constructor -> SoraKind.Method
            LspKind.Field, LspKind.Property -> SoraKind.Field
            LspKind.Variable, LspKind.Value -> SoraKind.Variable
            LspKind.Constant, LspKind.EnumMember -> SoraKind.Constant
            LspKind.Class, LspKind.Struct -> SoraKind.Class
            LspKind.Interface -> SoraKind.Interface
            LspKind.Enum -> SoraKind.Enum
            LspKind.Module, LspKind.File, LspKind.Folder -> SoraKind.Module
            LspKind.Keyword -> SoraKind.Keyword
            LspKind.Snippet -> SoraKind.Snippet
            else -> SoraKind.Text
        }
    }
}
