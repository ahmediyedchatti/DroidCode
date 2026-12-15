package com.shadowlord.codeide

import android.os.Bundle
import com.shadowlord.codeide.lsp.UniversalLspManager
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleSnippetCompletionItem
import io.github.rosemoe.sora.lang.completion.SnippetDescription
import io.github.rosemoe.sora.lang.completion.snippet.parser.CodeSnippetParser
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import org.eclipse.tm4e.core.grammar.IGrammar
import org.eclipse.tm4e.languageconfiguration.internal.model.LanguageConfiguration

/** TextMate highlighting, keyword and in-file word suggestions, plus code snippets and universal LSP support. */
class CodeLanguage(
    grammar: IGrammar,
    configuration: LanguageConfiguration?,
    private val lang: String,
) : TextMateLanguage(grammar, configuration, GrammarRegistry.getInstance(), ThemeRegistry.getInstance(), true) {

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle,
    ) {
        val prefix = CompletionHelper.computePrefix(content, position) { Character.isJavaIdentifierPart(it) }

        if (UniversalLspManager.isRunning(lang)) {
            val lspItems = UniversalLspManager.provideCompletions(
                file = java.io.File(""),
                langId = lang,
                line = position.line,
                column = position.column,
                prefixLength = prefix.length,
            )
            for (item in lspItems) {
                publisher.addItem(item)
            }
        }

        if (lang == "java") {
            JavaCompletionEngine.requireAutoComplete(content, position, publisher)
            super.requireAutoComplete(content, position, publisher, extraArguments)
            return
        }

        if (prefix.isNotEmpty()) {
            for (s in Snippets.of(lang)) {
                if (!s.prefix.startsWith(prefix, ignoreCase = true)) continue
                publisher.addItem(
                    SimpleSnippetCompletionItem(
                        s.prefix, s.description,
                        SnippetDescription(prefix.length, CodeSnippetParser.parse(s.body), true),
                    ),
                )
            }
        }
        super.requireAutoComplete(content, position, publisher, extraArguments)
    }
}
