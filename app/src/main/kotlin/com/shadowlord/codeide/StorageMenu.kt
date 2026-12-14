package com.shadowlord.codeide

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Locale

/** What the user picked in the folder dropdown. */
sealed class StorageChoice {
    object Linux : StorageChoice()
    class Local(val volume: Volume) : StorageChoice()
}

/** The dropdown behind the explorer's folder icon: Linux storage, every local drive, recent folders. */
object StorageMenu {

    fun show(
        activity: Activity,
        anchor: View,
        hasRoot: Boolean,
        recents: List<File>,
        onChoose: (StorageChoice) -> Unit,
        onRecent: (File) -> Unit,
        onClose: () -> Unit,
    ) {
        var popup: PopupWindow? = null
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, activity.dp(6), 0, activity.dp(6))
        }

        fun section(label: String) {
            col.addView(TextView(activity).apply {
                text = label
                textSize = 11f
                letterSpacing = 0.1f
                setTextColor(Ui.DIM)
                setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(4))
            }, lp(MATCH, WRAP))
        }

        fun item(icon: Int, tint: Int, title: String, sub: String?, action: () -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(10))
                setBackgroundResource(activity.rippleRes())
                setOnClickListener { popup?.dismiss(); action() }
            }
            row.addView(ImageView(activity).apply {
                setImageResource(icon)
                setColorFilter(tint)
            }, lp(activity.dp(22), activity.dp(22)))
            val texts = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(activity.dp(14), 0, 0, 0)
            }
            texts.addView(TextView(activity).apply {
                text = title
                textSize = 14f
                setTextColor(Ui.TEXT)
                maxLines = 1
            }, lp(MATCH, WRAP))
            if (sub != null) {
                texts.addView(TextView(activity).apply {
                    text = sub
                    textSize = 11f
                    setTextColor(Ui.DIM)
                    maxLines = 1
                }, lp(MATCH, WRAP))
            }
            row.addView(texts, lp(0, WRAP, 1f))
            col.addView(row, lp(MATCH, WRAP))
        }

        section("LINUX")
        item(R.drawable.ic_terminal, Ui.ACCENT, "Linux storage", "Home folder (~)") {
            onChoose(StorageChoice.Linux)
        }

        section("LOCAL STORAGE")
        val volumes = Volumes.list(activity)
        if (volumes.isEmpty()) {
            item(R.drawable.ic_hard_drive, Ui.DIM, "No storage found", null) {}
        }
        for (v in volumes) {
            item(
                if (v.removable) R.drawable.ic_sdcard else R.drawable.ic_hard_drive,
                Ui.ACCENT, v.label, space(v),
            ) { onChoose(StorageChoice.Local(v)) }
        }

        if (recents.isNotEmpty()) {
            section("RECENT")
            for (f in recents) {
                item(R.drawable.ic_folder, Color.parseColor("#DCB67A"), f.name.ifEmpty { f.path }, f.parent) { onRecent(f) }
            }
        }

        if (hasRoot) {
            col.addView(activity.divider(), lp(MATCH, 1).apply { topMargin = activity.dp(6); bottomMargin = activity.dp(2) })
            item(R.drawable.ic_close, Ui.DIM, "Close folder", null) { onClose() }
        }

        val scroll = ScrollView(activity).apply { addView(col) }
        val screen = activity.resources.displayMetrics
        val width = minOf(activity.dp(320), (screen.widthPixels * 0.92f).toInt())
        col.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = minOf(col.measuredHeight, (screen.heightPixels * 0.7f).toInt())

        val p = PopupWindow(scroll, width, height, true)
        p.setBackgroundDrawable(activity.card(Ui.SIDE, Ui.BORDER, 1, 12))
        p.elevation = activity.dp(10).toFloat()
        p.isOutsideTouchable = true
        popup = p
        // A small anchor (the folder icon) aligns the menu's right edge with it; a wide one aligns the left edges.
        val xOff = if (anchor.width < activity.dp(120)) anchor.width - width else 0
        p.showAsDropDown(anchor, xOff, activity.dp(2))
    }

    private fun space(v: Volume): String {
        val total = v.root.totalSpace
        val base = if (total > 0) {
            String.format(Locale.US, "%.1f GB free of %.0f GB", v.root.usableSpace / 1e9, total / 1e9)
        } else {
            "Size not available"
        }
        return if (v.removable) "$base · removable" else base
    }
}
