package com.shadowlord.codeide

import android.content.Context
import android.util.Log
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.eclipse.tm4e.core.registry.IThemeSource
import java.io.File

/**
 * Picks the language of a file and loads its TextMate grammar and colour theme from
 * assets/textmate. Grammars are loaded the first time a file of that kind is opened.
 */
object Syntax {
    private const val TAG = "Syntax"

    private val EXTENSIONS = mapOf(
        "java" to "java", "kt" to "kotlin", "kts" to "kotlin",
        "py" to "python", "pyw" to "python", "pyi" to "python",
        "js" to "javascript", "mjs" to "javascript", "cjs" to "javascript", "jsx" to "jsx",
        "ts" to "typescript", "mts" to "typescript", "cts" to "typescript", "tsx" to "tsx",
        "html" to "html", "htm" to "html", "xhtml" to "html",
        "css" to "css", "scss" to "scss",
        "json" to "json", "jsonc" to "jsonc",
        "xml" to "xml", "svg" to "xml", "csproj" to "xml", "plist" to "xml",
        "yml" to "yaml", "yaml" to "yaml", "toml" to "toml",
        "md" to "markdown", "markdown" to "markdown",
        "c" to "c", "h" to "c",
        "cpp" to "cpp", "cc" to "cpp", "cxx" to "cpp", "hpp" to "cpp", "hh" to "cpp", "ino" to "cpp",
        "cs" to "csharp", "go" to "go", "rs" to "rust", "dart" to "dart", "rb" to "ruby",
        "php" to "php", "lua" to "lua", "sh" to "shellscript", "bash" to "shellscript", "zsh" to "shellscript",
        "sql" to "sql", "gradle" to "groovy", "groovy" to "groovy",
        "mk" to "make", "ini" to "ini", "cfg" to "ini", "conf" to "ini", "properties" to "ini",
        "nix" to "nix", "swift" to "swift", "vue" to "vue", "svelte" to "svelte",
    )

    private val NAMES = mapOf(
        "dockerfile" to "docker", "containerfile" to "docker",
        "makefile" to "make", "gnumakefile" to "make",
        ".bashrc" to "shellscript", ".bash_profile" to "shellscript", ".profile" to "shellscript", ".zshrc" to "shellscript",
        ".gitconfig" to "ini", ".editorconfig" to "ini", ".env" to "ini",
        "gemfile" to "ruby", "rakefile" to "ruby",
    )

    fun languageFor(file: File): String? {
        val name = file.name.lowercase()
        return NAMES[name]
            ?: EXTENSIONS[name.substringAfterLast('.', "")]
            ?: if (name.startsWith("dockerfile.")) "docker" else null
    }

    /** Line comment (open to ""), or block comment for languages that only have those. */
    fun commentFor(lang: String): Pair<String, String>? = when (lang) {
        "java", "kotlin", "javascript", "typescript", "c", "cpp", "csharp", "go", "rust", "dart",
        "swift", "groovy", "php", "scss", "jsonc", "jsx", "tsx" -> "//" to ""
        "python", "ruby", "shellscript", "make", "docker", "yaml", "toml", "nix" -> "#" to ""
        "ini" -> ";" to ""
        "lua", "sql" -> "--" to ""
        "css" -> "/*" to "*/"
        "html", "xml", "vue", "svelte", "markdown" -> "<!--" to "-->"
        else -> null
    }

    private var ready = false
    private val scopes = HashMap<String, String>()

    private fun init(context: Context) {
        if (ready) return
        FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(context.applicationContext.assets))
        ready = true
    }

    /** Makes the theme that matches the app theme current. Call before [language] and [colors]. */
    fun applyTheme(context: Context) {
        init(context)
        // The grammar registry must exist before the theme changes, so that it hears about it.
        GrammarRegistry.getInstance()
        val key = Prefs.theme(context)
        val light = Ui.isLight()
        val theme = when {
            "darcula" in key -> "one-dark-pro"
            "nord" in key -> "nord"
            "monokai" in key -> "monokai"
            light -> "github-light"
            else -> "dark-plus"
        }
        val background = "#%06X".format(Ui.BG and 0xFFFFFF)
        val name = "$theme-$background"
        val registry = ThemeRegistry.getInstance()
        if (registry.currentThemeModel.name == name || registry.setTheme(name)) return
        val json = context.assets.open("textmate/themes/$theme.json").bufferedReader().use { it.readText() }
            .replace("@BG@", background)
            .replace("@NAME@", name)
        val model = ThemeModel(IThemeSource.fromString(IThemeSource.ContentType.JSON, json), name)
        model.isDark = !light
        registry.loadTheme(model)
    }

    fun colors(): TextMateColorScheme =
        AppColorScheme(ThemeRegistry.getInstance(), ThemeRegistry.getInstance().currentThemeModel)

    /** Colours the parts around the text to match the app theme. */
    fun paint(s: EditorColorScheme) {
        s.setColor(EditorColorScheme.WHOLE_BACKGROUND, Ui.BG)
        s.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, Ui.BG)
        s.setColor(EditorColorScheme.LINE_DIVIDER, Ui.BORDER)
        // Matching brackets: a soft box like VS Code. 0 keeps the text colour (the library's default paints it black).
        s.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, 0)
        s.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_UNDERLINE, 0)
        s.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, (Ui.TEXT and 0xFFFFFF) or 0x33000000)
        s.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, Ui.SIDE)
        s.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, Ui.SELECTED)
        s.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, Ui.TEXT)
        s.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, Ui.DIM)
    }

    /** The library resets all colours whenever a theme is applied, so ours are added after each reset. */
    private class AppColorScheme(registry: ThemeRegistry, model: ThemeModel) : TextMateColorScheme(registry, model) {
        override fun applyDefault() {
            super.applyDefault()
            Syntax.paint(this)
        }
    }

    /** The language object for one editor, or null if it cannot be loaded. */
    fun language(context: Context, lang: String): CodeLanguage? {
        init(context)
        return try {
            val registry = GrammarRegistry.getInstance()
            val scope = scopes[lang] ?: run {
                val loaded = registry.loadGrammars("textmate/load/$lang.json")
                // The list ends with the language itself; the ones before it are embedded in it.
                loaded.last().scopeName.also { scopes[lang] = it }
            }
            val grammar = registry.findGrammar(scope) ?: return null
            CodeLanguage(grammar, registry.findLanguageConfiguration(scope), lang).apply {
                setCompleterKeywords(Snippets.keywords(lang))
                useTab(lang == "go" || lang == "make")
            }
        } catch (e: Exception) {
            Log.w(TAG, "No highlighting for $lang", e)
            null
        }
    }
}
