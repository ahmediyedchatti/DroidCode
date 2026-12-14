package com.shadowlord.codeide

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar

/**
 * A small browser for what you are building: address bar, back, reload and the page.
 * The WebView is only created the first time the panel is opened, so it costs nothing until then.
 *
 * Servers started in the terminal are reachable at localhost, because proot shares the
 * phone's network. Plain http is only allowed for localhost (see network_security_config.xml).
 */
class PreviewPanel(
    private val activity: Activity,
    sideBorder: Boolean,
    private val onClose: () -> Unit,
) : LinearLayout(activity) {

    private val address = EditText(activity)
    private val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val body = FrameLayout(activity)
    private val back: ImageView
    private var web: WebView? = null

    /** The last server seen in the terminal. Opened when the panel is shown with nothing loaded yet. */
    var suggested: String? = null

    private var lastUrl: String? = null
    private var loadedAny = false

    init {
        orientation = HORIZONTAL
        visibility = View.GONE
        setBackgroundColor(Ui.BG)
        if (sideBorder) addView(activity.divider(), lp(1, MATCH))

        val column = LinearLayout(activity).apply { orientation = VERTICAL }
        addView(column, lp(0, MATCH, 1f))

        val header = LinearLayout(activity).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.SIDE)
            setPadding(dp(4), 0, dp(4), 0)
        }
        back = activity.iconButton(R.drawable.ic_arrow_left, Ui.DIM, "Back") { goBack() }
        back.alpha = 0.4f
        header.addView(back, lp(dp(40), dp(40)))

        address.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.DIM)
            hint = "port or address, e.g. 5173"
            imeOptions = EditorInfo.IME_ACTION_GO
            background = activity.card(Ui.BG, Ui.BORDER, 1, 8)
            setPadding(dp(12), 0, dp(12), 0)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) { go(); true } else false
            }
        }
        header.addView(address, lp(0, dp(34), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        header.addView(activity.iconButton(R.drawable.ic_refresh, Ui.DIM, "Reload") { reload() }, lp(dp(40), dp(40)))
        header.addView(activity.iconButton(R.drawable.ic_close, Ui.DIM, "Close preview") { onClose() }, lp(dp(40), dp(40)))
        column.addView(header, lp(MATCH, dp(44)))

        progress.max = 100
        progress.visibility = View.GONE
        progress.progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        column.addView(progress, lp(MATCH, dp(2)))
        column.addView(body, lp(MATCH, 0, 1f))
    }

    // ---------------------------------------------------------------- public

    /** Shows the panel. Loads [url] if given, otherwise keeps the page or opens the last server found. */
    fun open(url: String?) {
        visibility = View.VISIBLE
        val target = url ?: if (loadedAny) null else suggested
        when {
            target != null -> load(target)
            !loadedAny -> {
                ensureWeb().loadDataWithBaseURL(
                    null,
                    page(
                        "Nothing to preview yet",
                        "Start a dev server in the terminal (press Run on a project, or type <b>npm run dev</b>). " +
                            "It shows up here by itself. You can also type a port such as <b>5173</b> in the bar above.",
                    ),
                    "text/html", "utf-8", null,
                )
            }
        }
    }

    /** Back inside the page. False when there is nothing to go back to. */
    fun goBack(): Boolean {
        val w = web ?: return false
        if (!w.canGoBack()) return false
        w.goBack()
        return true
    }

    fun reload() {
        val w = web ?: return
        val url = lastUrl
        if (url != null) w.loadUrl(url) else w.reload()
    }

    fun pause() { web?.onPause() }
    fun resume() { web?.onResume() }

    fun destroy() {
        web?.let { body.removeView(it); it.destroy() }
        web = null
    }

    // ---------------------------------------------------------------- internals

    private fun go() {
        val url = normalize(address.text.toString()) ?: return
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(address.windowToken, 0)
        load(url)
    }

    private fun load(url: String) {
        val w = ensureWeb()
        lastUrl = url
        loadedAny = true
        address.setText(url)
        w.loadUrl(url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWeb(): WebView {
        web?.let { return it }
        if ((activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true) // chrome://inspect on a PC
        }
        val w = WebView(activity)
        w.setBackgroundColor(Color.WHITE) // pages without a background expect white, like in a browser
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true // honour <meta name="viewport">
            allowFileAccess = true // lets an .html file from the editor open with its css and js
        }
        w.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
                if (url != null && !url.startsWith("data:")) {
                    lastUrl = url
                    address.setText(url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                back.alpha = if (view?.canGoBack() == true) 1f else 0.4f
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                val req = request ?: return
                if (!req.isForMainFrame) return
                val what = TextUtils.htmlEncode(req.url.toString())
                val why = TextUtils.htmlEncode(error?.description?.toString() ?: "unknown error")
                view?.loadDataWithBaseURL(
                    null,
                    page(
                        "Can't open this page",
                        "$what<br><br>$why<br><br>If this is a local server, make sure it is still running in the " +
                            "terminal and listens on that port, then press reload.",
                    ),
                    "text/html", "utf-8", null,
                )
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
            }
        }
        body.addView(w, FrameLayout.LayoutParams(MATCH, MATCH))
        web = w
        return w
    }

    /** "5173" -> http://localhost:5173, "example.com" -> https://example.com. Null for an empty bar. */
    private fun normalize(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        if (s.all { it.isDigit() }) return "http://localhost:$s"
        if (s.startsWith(":") && s.drop(1).all { it.isDigit() }) return "http://localhost$s"
        if (!s.contains("://")) {
            s = (if (LOCAL.matches(s)) "http://" else "https://") + s
        }
        // A browser cannot open 0.0.0.0, which is how servers often print their address.
        return s.replace("://0.0.0.0", "://localhost").replace("://[::1]", "://localhost").replace("://[::]", "://localhost")
    }

    /** A page in the current theme, for messages shown instead of a website. */
    private fun page(title: String, bodyHtml: String): String {
        fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)
        return "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>" +
            "<body style='margin:0;padding:28px;font-family:sans-serif;background:${hex(Ui.BG)};color:${hex(Ui.TEXT)}'>" +
            "<h3 style='margin:0 0 12px;color:${hex(Ui.STRONG)}'>$title</h3>" +
            "<p style='margin:0;line-height:1.55;color:${hex(Ui.DIM)};word-break:break-word'>$bodyHtml</p>" +
            "</body></html>"
    }

    private companion object {
        val LOCAL = Regex("^(localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::1?\\])(:\\d+)?(/.*)?$")
    }
}
