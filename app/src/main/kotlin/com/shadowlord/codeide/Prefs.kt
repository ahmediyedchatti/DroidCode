package com.shadowlord.codeide

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("droidcode", Context.MODE_PRIVATE)

    fun onboarded(c: Context) = sp(c).getBoolean("onboarded", false)
    fun setOnboarded(c: Context, v: Boolean) { sp(c).edit().putBoolean("onboarded", v).apply() }

    /** Linux user name. Null = not chosen yet, empty = use root. */
    fun user(c: Context): String? = sp(c).getString("user", null)
    fun setUser(c: Context, name: String) { sp(c).edit().putString("user", name).apply() }
    fun distro(c: Context): String? = sp(c).getString("distro", null)
    fun setDistro(c: Context, id: String?) { sp(c).edit().putString("distro", id).apply() }

    fun theme(c: Context): String = sp(c).getString("theme", null) ?: Extensions.DEFAULT_THEME
    fun setTheme(c: Context, key: String) { sp(c).edit().putString("theme", key).apply() }

    fun root(c: Context): String? = sp(c).getString("root", null)
    fun setRoot(c: Context, path: String) { sp(c).edit().putString("root", path).apply() }

    fun recentRoots(c: Context): List<String> =
        (sp(c).getString("recentRoots", "") ?: "").split('\n').filter { it.isNotBlank() }
    fun addRecentRoot(c: Context, path: String) {
        val list = (listOf(path) + recentRoots(c).filter { it != path }).take(6)
        sp(c).edit().putString("recentRoots", list.joinToString("\n")).apply()
    }

    fun openFiles(c: Context): List<String> =
        (sp(c).getString("open", "") ?: "").split('\n').filter { it.isNotBlank() }
    fun currentFile(c: Context): String? = sp(c).getString("current", null)
    fun setOpen(c: Context, files: List<String>, current: String?) {
        sp(c).edit().putString("open", files.joinToString("\n")).putString("current", current).apply()
    }

    fun recent(c: Context): List<String> =
        (sp(c).getString("recent", "") ?: "").split('\n').filter { it.isNotBlank() }
    fun addRecent(c: Context, path: String) {
        val list = (listOf(path) + recent(c).filter { it != path }).take(8)
        sp(c).edit().putString("recent", list.joinToString("\n")).apply()
    }

    fun fontSize(c: Context): Float = sp(c).getFloat("fontSize", 14f)
    fun setFontSize(c: Context, v: Float) { sp(c).edit().putFloat("fontSize", v).apply() }

    fun tabSize(c: Context): Int = sp(c).getInt("tabSize", 4)
    fun setTabSize(c: Context, v: Int) { sp(c).edit().putInt("tabSize", v).apply() }

    fun wordWrap(c: Context): Boolean = sp(c).getBoolean("wordWrap", true)
    fun setWordWrap(c: Context, v: Boolean) { sp(c).edit().putBoolean("wordWrap", v).apply() }

    fun lineNumbers(c: Context): Boolean = sp(c).getBoolean("lineNumbers", true)
    fun setLineNumbers(c: Context, v: Boolean) { sp(c).edit().putBoolean("lineNumbers", v).apply() }

    fun gitName(c: Context): String = sp(c).getString("gitName", "") ?: ""
    fun setGitName(c: Context, v: String) { sp(c).edit().putString("gitName", v).apply() }

    fun gitEmail(c: Context): String = sp(c).getString("gitEmail", "") ?: ""
    fun setGitEmail(c: Context, v: String) { sp(c).edit().putString("gitEmail", v).apply() }

    fun shell(c: Context): String = sp(c).getString("shell", "/bin/bash") ?: "/bin/bash"
    fun setShell(c: Context, v: String) { sp(c).edit().putString("shell", v).apply() }

    fun starshipPreset(c: Context): String = sp(c).getString("starshipPreset", "default") ?: "default"
    fun setStarshipPreset(c: Context, v: String) { sp(c).edit().putString("starshipPreset", v).apply() }

    fun explorerWidth(c: Context): Int = sp(c).getInt("explorerWidth", 260)
    fun setExplorerWidth(c: Context, v: Int) { sp(c).edit().putInt("explorerWidth", v).apply() }

    fun terminalHeight(c: Context): Int = sp(c).getInt("terminalHeight", 280)
    fun setTerminalHeight(c: Context, v: Int) { sp(c).edit().putInt("terminalHeight", v).apply() }
}
