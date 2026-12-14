package com.shadowlord.codeide

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.Locale

fun fmtBytes(n: Long): String =
    if (n >= 1_000_000_000L) String.format(Locale.US, "%.2f GB", n / 1e9)
    else String.format(Locale.US, "%.1f MB", n / 1e6)

/** (title, detail) for a download state. */
fun describe(s: DownloadState): Pair<String, String> {
    val name = s.distro?.name ?: "Linux environment"
    val pct = if (s.total > 0) (s.done * 100 / s.total).toInt() else -1
    return when (s.phase) {
        Phase.RESOLVING -> "Preparing $name" to "Looking up the latest build…"
        Phase.DOWNLOADING -> "Downloading $name" to
            (if (pct >= 0) "$pct%  ·  ${fmtBytes(s.done)} of ${fmtBytes(s.total)}" else fmtBytes(s.done))
        Phase.VERIFYING -> "Verifying $name" to "Checking the SHA-256 checksum…"
        Phase.DONE -> "$name downloaded" to "Ready to set up"
        Phase.FAILED -> "Download failed" to (s.message ?: "Unknown error")
        Phase.CANCELED -> "Download canceled" to name
        Phase.IDLE -> "" to ""
    }
}

/** 0..1000 for a determinate bar, or -1 for indeterminate. */
fun fraction(s: DownloadState): Int = when (s.phase) {
    Phase.DOWNLOADING -> if (s.total > 0) (s.done * 1000 / s.total).toInt() else -1
    Phase.DONE -> 1000
    else -> -1
}

/** Base for views that follow [DownloadTracker] while they are on screen. */
abstract class DownloadObserverView(protected val activity: Activity) : LinearLayout(activity) {
    private var remove: (() -> Unit)? = null
    protected var state = DownloadState()

    protected abstract fun render(s: DownloadState)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        remove = DownloadTracker.observe { state = it; render(it) }
    }

    override fun onDetachedFromWindow() {
        remove?.invoke()
        remove = null
        super.onDetachedFromWindow()
    }

    /** Cancel while running, retry after a failure, dismiss otherwise. */
    protected fun primaryAction() {
        val s = state
        when {
            s.active -> DistroDownloadService.cancel(activity)
            s.phase == Phase.FAILED -> s.distro?.let { DistroDownloadService.start(activity, it.id) }
            else -> DownloadTracker.reset()
        }
    }

    protected fun styleBar(bar: ProgressBar) {
        bar.max = 1000
        bar.progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Ui.BORDER)
        bar.indeterminateTintList = ColorStateList.valueOf(Ui.ACCENT)
    }

    protected fun applyBar(bar: ProgressBar, s: DownloadState) {
        bar.visibility = if (s.active || s.phase == Phase.DONE) View.VISIBLE else View.GONE
        val f = fraction(s)
        if (f < 0) {
            bar.isIndeterminate = true
        } else {
            bar.isIndeterminate = false
            bar.progress = f
        }
    }

    protected fun actionIcon(s: DownloadState) =
        if (s.phase == Phase.FAILED) R.drawable.ic_refresh else R.drawable.ic_close

    protected fun actionDesc(s: DownloadState) = when {
        s.active -> "Cancel download"
        s.phase == Phase.FAILED -> "Retry download"
        else -> "Dismiss"
    }
}

/** Phone: a floating card above the bottom navigation, like Discord's call bar. */
class DownloadPill(activity: Activity) : DownloadObserverView(activity) {
    private val icon = ImageView(activity)
    private val title = TextView(activity)
    private val detail = TextView(activity)
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val action = ImageView(activity)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = activity.card(Ui.SIDE, Ui.BORDER, 1, 14)
        setPadding(dp(12), dp(10), dp(6), dp(10))
        visibility = View.GONE
        elevation = dp(6).toFloat()

        icon.setColorFilter(Ui.ACCENT)
        addView(icon, lp(dp(24), dp(24)))

        title.textSize = 13f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(Ui.STRONG)
        title.maxLines = 1
        detail.textSize = 11f
        detail.setTextColor(Ui.DIM)
        detail.maxLines = 2
        styleBar(bar)
        val col = LinearLayout(activity).apply {
            orientation = VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
            addView(title, lp(MATCH, WRAP))
            addView(detail, lp(MATCH, WRAP))
            addView(bar, lp(MATCH, dp(4)).apply { topMargin = dp(6) })
        }
        addView(col, lp(0, WRAP, 1f))

        action.scaleType = ImageView.ScaleType.CENTER
        action.setColorFilter(Ui.DIM)
        action.setBackgroundResource(activity.rippleRes())
        action.setOnClickListener { primaryAction() }
        addView(action, lp(dp(40), dp(40)))
    }

    override fun render(s: DownloadState) {
        if (s.phase == Phase.IDLE) { visibility = View.GONE; return }
        visibility = View.VISIBLE
        val (t, d) = describe(s)
        title.text = t
        detail.text = d
        icon.setImageResource(if (s.phase == Phase.DONE) R.drawable.ic_check else R.drawable.ic_download)
        applyBar(bar, s)
        action.setImageResource(actionIcon(s))
        action.contentDescription = actionDesc(s)
    }
}

/** Tablet: a compact indicator at the right end of the status bar, like IntelliJ's background tasks. */
class DownloadStrip(activity: Activity) : DownloadObserverView(activity) {
    private val text = TextView(activity)
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val action = ImageView(activity)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE

        text.textSize = 12f
        text.setTextColor(Ui.STATUS_TEXT)
        text.maxLines = 1
        addView(text, lp(WRAP, WRAP))

        styleBar(bar)
        bar.progressTintList = ColorStateList.valueOf(Ui.STATUS_TEXT)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Ui.STATUS_TEXT and 0x55FFFFFF)
        bar.indeterminateTintList = ColorStateList.valueOf(Ui.STATUS_TEXT)
        addView(bar, lp(dp(96), dp(4)).apply { leftMargin = dp(10) })

        action.scaleType = ImageView.ScaleType.CENTER
        action.setColorFilter(Ui.STATUS_TEXT)
        action.setBackgroundResource(activity.rippleRes())
        action.setOnClickListener { primaryAction() }
        addView(action, lp(dp(28), dp(28)).apply { leftMargin = dp(4) })
    }

    override fun render(s: DownloadState) {
        if (s.phase == Phase.IDLE) { visibility = View.GONE; return }
        visibility = View.VISIBLE
        val pct = if (s.total > 0) " · " + (s.done * 100 / s.total) + "%" else ""
        text.text = when (s.phase) {
            Phase.DOWNLOADING -> "Downloading ${s.distro?.name ?: ""}$pct"
            Phase.RESOLVING -> "Preparing ${s.distro?.name ?: ""}"
            Phase.VERIFYING -> "Verifying ${s.distro?.name ?: ""}"
            Phase.DONE -> "${s.distro?.name ?: "Environment"} downloaded"
            Phase.FAILED -> "Download failed"
            else -> "Download canceled"
        }
        applyBar(bar, s)
        action.setImageResource(actionIcon(s))
        action.contentDescription = actionDesc(s)
    }
}
