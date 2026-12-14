package com.shadowlord.codeide

import android.content.Context
import android.graphics.Color
import org.json.JSONObject
import java.io.File

class Theme(
    val key: String,
    val id: String,
    val label: String,
    /** Which Sora editor scheme to start from: vs2019, darcula, github, eclipse or notepadxx. */
    val base: String,
    val colors: Map<String, String>,
)

class ExtCommand(val id: String, val title: String, val shell: String)

class Extension(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val themes: List<Theme>,
    val commands: List<ExtCommand>,
    val builtIn: Boolean,
)

/**
 * Extensions are JSON files (extension.json). They can contribute themes and shell commands.
 * No extension code is ever executed; commands only run when the user taps Run and confirms.
 */
object Extensions {
    const val DEFAULT_THEME = "droidcode.themes/dark-plus"
    private const val MAX_BYTES = 256 * 1024
    private val ID = Regex("[a-z0-9][a-z0-9._-]{2,63}")
    private val SUB_ID = Regex("[a-z0-9][a-z0-9-]{0,40}")

    private val BUILTIN_JSON = """
{"id":"droidcode.themes","name":"DroidCode Themes","version":"1.0.0","author":"DroidCode",
 "description":"Built-in color themes.",
 "contributes":{"themes":[
  {"id":"dark-plus","label":"Dark+ (default)","base":"vs2019","colors":{}},
  {"id":"darcula","label":"Darcula","base":"darcula","colors":{"bg":"#2B2B2B","side":"#3C3F41","activity":"#313335","panel":"#232425","border":"#4B4B4B","text":"#A9B7C6","dim":"#9AA7B2","icon":"#8C979F","accent":"#589DF6","status":"#3C3F41","key":"#4C5052","selected":"#0D293E","tabIdle":"#3C3F41","strong":"#FFFFFF","keyText":"#D0D6DB","statusText":"#BBBBBB"}},
  {"id":"nord","label":"Nord","base":"vs2019","colors":{"bg":"#2E3440","side":"#3B4252","activity":"#242933","panel":"#272C36","border":"#434C5E","text":"#D8DEE9","dim":"#A3AFC4","icon":"#81A1C1","accent":"#88C0D0","status":"#434C5E","key":"#4C566A","selected":"#434C5E","tabIdle":"#343B49","strong":"#ECEFF4","keyText":"#ECEFF4","statusText":"#ECEFF4"}},
  {"id":"monokai","label":"Monokai","base":"vs2019","colors":{"bg":"#272822","side":"#1E1F1C","activity":"#171814","panel":"#1B1C18","border":"#3E3D32","text":"#F8F8F2","dim":"#B0AE9A","icon":"#A6A28C","accent":"#A6E22E","status":"#3E3D32","key":"#3E3D32","selected":"#49483E","tabIdle":"#21221D","strong":"#FFFFFF","keyText":"#F8F8F2","statusText":"#F8F8F2"}},
  {"id":"github-light","label":"GitHub Light","base":"github","colors":{"bg":"#FFFFFF","side":"#F6F8FA","activity":"#E7ECF0","panel":"#F6F8FA","border":"#D0D7DE","text":"#1F2328","dim":"#57606A","icon":"#57606A","accent":"#0969DA","status":"#0969DA","key":"#E1E6EB","selected":"#DDE6F0","tabIdle":"#EEF1F4","strong":"#000000","keyText":"#1F2328","statusText":"#FFFFFF"}}
 ]}}
""".trimIndent()

    private val builtin: Extension by lazy { parse(BUILTIN_JSON, true) }

    fun dir(ctx: Context): File = File(ctx.filesDir, "extensions").apply { mkdirs() }

    fun all(ctx: Context): List<Extension> = listOf(builtin) + user(ctx)

    fun user(ctx: Context): List<Extension> =
        (dir(ctx).listFiles() ?: emptyArray())
            .filter { it.isDirectory }
            .mapNotNull { d -> runCatching { parse(File(d, "extension.json").readText(), false) }.getOrNull() }
            .sortedBy { it.name.lowercase() }

    fun findTheme(ctx: Context, key: String): Theme =
        all(ctx).flatMap { it.themes }.firstOrNull { it.key == key } ?: builtin.themes.first()

    /** Downloads and validates an extension.json. Nothing is saved until [save] is called. Run off the main thread. */
    fun fetch(url: String): Pair<Extension, String> {
        val raw = Http.text(url, MAX_BYTES)
        return parse(raw, false) to raw
    }

    fun save(ctx: Context, ext: Extension, raw: String) {
        require(ext.id != builtin.id) { "That id is reserved" }
        val d = File(dir(ctx), ext.id).apply { mkdirs() }
        File(d, "extension.json").writeText(raw)
    }

    fun uninstall(ctx: Context, ext: Extension) {
        if (!ext.builtIn) File(dir(ctx), ext.id).deleteRecursively()
    }

    fun parse(raw: String, builtIn: Boolean): Extension {
        val o = JSONObject(raw)
        val id = o.getString("id")
        require(ID.matches(id)) { "Invalid extension id: use lowercase letters, digits, . _ -" }
        val contrib = o.optJSONObject("contributes") ?: JSONObject()

        val themes = ArrayList<Theme>()
        contrib.optJSONArray("themes")?.let { arr ->
            require(arr.length() <= 10) { "Too many themes" }
            for (i in 0 until arr.length()) {
                val t = arr.getJSONObject(i)
                val tid = t.getString("id")
                require(SUB_ID.matches(tid)) { "Invalid theme id: $tid" }
                val colors = HashMap<String, String>()
                t.optJSONObject("colors")?.let { co ->
                    for (k in co.keys()) {
                        val v = co.getString(k)
                        Color.parseColor(v) // throws on an invalid color
                        colors[k] = v
                    }
                }
                themes.add(Theme("$id/$tid", tid, t.optString("label", tid), t.optString("base", "vs2019"), colors))
            }
        }

        val commands = ArrayList<ExtCommand>()
        contrib.optJSONArray("commands")?.let { arr ->
            require(arr.length() <= 30) { "Too many commands" }
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                val title = c.getString("title").trim()
                val shell = c.getString("command").trim()
                require(title.isNotEmpty() && shell.isNotEmpty() && shell.length <= 500) { "Invalid command entry" }
                commands.add(ExtCommand(c.optString("id", "cmd$i"), title, shell))
            }
        }

        return Extension(
            id, o.optString("name", id), o.optString("version", "0.0.0"), o.optString("author", "unknown"),
            o.optString("description", ""), themes, commands, builtIn,
        )
    }
}
