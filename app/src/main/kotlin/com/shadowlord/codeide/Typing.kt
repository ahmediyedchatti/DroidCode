package com.shadowlord.codeide

/**
 * Rules for smart typing that the editor library does not do itself. Plain string functions,
 * no Android types. They only look at the current line.
 */
object Typing {
    /** Let the editor handle the key (it adds the closing half of a pair). */
    const val PAIR = 0
    /** The closer is already there: just move the cursor over it. */
    const val SKIP = 1
    /** Insert only the typed character. */
    const val PLAIN = 2

    private val MARKUP = setOf("html", "xml", "vue", "svelte", "php", "jsx", "tsx", "markdown")
    private val VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr",
    )
    private val STRING_PREFIXES = setOf("f", "r", "b", "u", "rb", "br", "fr", "rf")
    private val OPEN_TAG = Regex("<([A-Za-z][A-Za-z0-9_.:-]*)(\\s[^<>]*)?$")

    fun onType(line: String, col: Int, ch: Char, lang: String): Int {
        val next = if (col < line.length) line[col] else ' '
        return when (ch) {
            ')', ']', '}' -> if (next == ch && !needsCloser(line, ch)) SKIP else PAIR
            '(', '[', '{' -> if (isWord(next)) PLAIN else PAIR
            '"', '\'', '`' -> onQuote(line, col, ch, next, lang)
            else -> PAIR
        }
    }

    private fun onQuote(line: String, col: Int, ch: Char, next: Char, lang: String): Int {
        val inside = count(line, col, ch) % 2 == 1
        return when {
            next == ch && inside -> SKIP
            // The third quote of a Python or Kotlin """ string.
            col >= 2 && line[col - 1] == ch && line[col - 2] == ch -> PLAIN
            // An apostrophe in a word ("don't") or a Rust lifetime, not the start of a string.
            ch == '\'' && col > 0 && isWord(line[col - 1]) && !(lang == "python" && wordBefore(line, col) in STRING_PREFIXES) -> PLAIN
            inside || isWord(next) -> PLAIN
            else -> PAIR
        }
    }

    /** True when backspace at [col] should remove both halves of an empty pair. */
    fun deletesPair(line: String, col: Int): Boolean {
        if (col <= 0 || col >= line.length) return false
        val open = line[col - 1]
        val close = line[col]
        return when (open) {
            '(' -> close == ')'
            '[' -> close == ']'
            '{' -> close == '}'
            '"', '\'', '`' -> close == open && count(line, col - 1, open) % 2 == 0
            else -> false
        }
    }

    /** The tag to add after typing '>' at [col], for example "</div>", or null. */
    fun closingTag(line: String, col: Int, lang: String): String? {
        if (lang !in MARKUP || lang == "markdown") return null
        val before = line.substring(0, col)
        val m = OPEN_TAG.find(before) ?: return null
        val name = m.groupValues[1]
        val attrs = m.groupValues[2]
        if (attrs.endsWith("/") || attrs.count { it == '"' } % 2 == 1 || attrs.count { it == '{' } > attrs.count { it == '}' }) return null
        // In JavaScript, "useState<string>" is a type argument and not a tag.
        if ((lang == "jsx" || lang == "tsx" || lang == "php") && m.range.first > 0 && isWord(before[m.range.first - 1])) return null
        if (lang != "xml" && name.lowercase() in VOID_TAGS && lang != "jsx" && lang != "tsx") return null
        val tag = "</$name>"
        return if (line.substring(col).startsWith(tag)) null else tag
    }

    /** True if the line has more openers than closers, so another closer is really wanted. */
    private fun needsCloser(line: String, close: Char): Boolean {
        val open = when (close) { ')' -> '('; ']' -> '['; else -> '{' }
        var depth = 0
        var quote = ' '
        var escaped = false
        for (c in line) {
            if (escaped) { escaped = false; continue }
            if (c == '\\') { escaped = true; continue }
            if (quote != ' ') { if (c == quote) quote = ' '; continue }
            if (c == '"' || c == '`') quote = c
            else if (c == open) depth++
            else if (c == close) depth--
        }
        return depth > 0
    }

    /** Unescaped [ch] characters before [end]. */
    private fun count(line: String, end: Int, ch: Char): Int {
        var n = 0
        var escaped = false
        for (i in 0 until end) {
            val c = line[i]
            if (escaped) { escaped = false; continue }
            if (c == '\\') escaped = true else if (c == ch) n++
        }
        return n
    }

    private fun wordBefore(line: String, col: Int): String {
        var start = col
        while (start > 0 && isWord(line[start - 1])) start--
        return line.substring(start, col).lowercase()
    }

    private fun isWord(c: Char) = Character.isLetterOrDigit(c) || c == '_'
}
