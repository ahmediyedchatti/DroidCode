package com.shadowlord.codeide

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils

/** Color tokens. Themes (built in or from extensions) overwrite these through [apply]. */
object Ui {
    var BG = 0; var SIDE = 0; var ACTIVITY = 0; var PANEL = 0; var BORDER = 0
    var TEXT = 0; var DIM = 0; var ICON = 0; var ACCENT = 0; var STATUS = 0
    var KEY = 0; var SELECTED = 0; var TAB_IDLE = 0
    var STRONG = 0; var KEY_TEXT = 0; var STATUS_TEXT = 0
    var BASE = "vs2019"
    val GREEN = Color.parseColor("#2F7D5B")
    val RUN = Color.parseColor("#4EC9B0")

    private val DEFAULTS = mapOf(
        "bg" to "#1E1E1E", "side" to "#252526", "activity" to "#333333", "panel" to "#18181A",
        "border" to "#3C3C3C", "text" to "#D4D4D4", "dim" to "#BDBDBD", "icon" to "#9D9D9D",
        "accent" to "#3794FF", "status" to "#0B5CAD", "key" to "#3A3A3D", "selected" to "#37373D",
        "tabIdle" to "#2D2D2D", "strong" to "#FFFFFF", "keyText" to "#E6E6E6", "statusText" to "#FFFFFF",
    )

    fun apply(t: Theme) {
        val m = DEFAULTS + t.colors
        fun c(k: String) = Color.parseColor(m.getValue(k))
        BG = c("bg"); SIDE = c("side"); ACTIVITY = c("activity"); PANEL = c("panel"); BORDER = c("border")
        TEXT = c("text"); DIM = c("dim"); ICON = c("icon"); ACCENT = c("accent"); STATUS = c("status")
        KEY = c("key"); SELECTED = c("selected"); TAB_IDLE = c("tabIdle")
        STRONG = c("strong"); KEY_TEXT = c("keyText"); STATUS_TEXT = c("statusText")
        BASE = t.base
    }

    fun isLight() = ColorUtils.calculateLuminance(SIDE) > 0.5
    fun contrastOn(color: Int) = if (ColorUtils.calculateLuminance(color) > 0.5) Color.BLACK else Color.WHITE

    init { apply(Theme("default", "default", "Default", "vs2019", emptyMap())) }
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Int): Int = context.dp(v)

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

fun Context.rounded(color: Int, radiusDp: Int): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

fun Context.card(fill: Int, stroke: Int, strokeDp: Int, radiusDp: Int): GradientDrawable =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(strokeDp), stroke)
    }

fun Context.rippleRes(): Int {
    val tv = TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
    return tv.resourceId
}

fun Context.divider(): View = View(this).apply { setBackgroundColor(Ui.BORDER) }

fun Context.iconButton(res: Int, tint: Int, desc: String, onClick: (View) -> Unit): ImageView =
    ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        setBackgroundResource(rippleRes())
        setOnClickListener { onClick(it) }
    }
