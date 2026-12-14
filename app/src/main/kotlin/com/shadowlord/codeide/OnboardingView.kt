package com.shadowlord.codeide

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** First-run screen: welcome text, distro cards (with package manager), Install and Skip. */
class OnboardingView(
    private val activity: Activity,
    private val tablet: Boolean,
    private val onDone: (Distro?) -> Unit,
) : LinearLayout(activity) {

    private var selected: Distro? = null
    private val cards = LinkedHashMap<String, LinearLayout>()
    private val checks = LinkedHashMap<String, ImageView>()
    private val install = TextView(activity)

    init {
        orientation = VERTICAL
        setBackgroundColor(Ui.BG)

        val content = LinearLayout(activity).apply {
            orientation = VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(20))
        }
        content.addView(TextView(activity).apply {
            text = "Welcome to DroidCode"
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))
        content.addView(TextView(activity).apply {
            text = "Pick a Linux environment. It downloads in the background while you start coding."
            textSize = 14f
            setTextColor(Ui.DIM)
            setPadding(0, dp(8), 0, dp(24))
        }, lp(MATCH, WRAP))
        content.addView(TextView(activity).apply {
            text = "CHOOSE YOUR DISTRO"
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(Ui.DIM)
            setPadding(0, 0, 0, dp(10))
        }, lp(MATCH, WRAP))

        for (d in Catalog.all) content.addView(card(d), lp(MATCH, WRAP).apply { bottomMargin = dp(10) })

        val scroll = ScrollView(activity)
        val width = if (tablet) dp(640) else MATCH
        scroll.addView(content, FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER_HORIZONTAL))
        addView(scroll, lp(MATCH, 0, 1f))

        // Bottom bar
        val bottom = LinearLayout(activity).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Ui.SIDE)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        install.gravity = Gravity.CENTER
        install.textSize = 15f
        install.typeface = Typeface.DEFAULT_BOLD
        install.setOnClickListener { selected?.let { onDone(it) } }
        bottom.addView(install, lp(if (tablet) dp(400) else MATCH, dp(48)))
        val skip = TextView(activity).apply {
            text = "Skip for now"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Ui.DIM)
            setBackgroundResource(activity.rippleRes())
            setOnClickListener { onDone(null) }
        }
        bottom.addView(skip, lp(dp(200), dp(40)).apply { topMargin = dp(4) })
        addView(bottom, lp(MATCH, WRAP))

        updateInstall()
    }

    private fun card(d: Distro): View {
        val row = LinearLayout(activity).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = activity.card(Ui.SIDE, Ui.BORDER, 1, 12)
            isClickable = true
            setOnClickListener { select(d) }
        }
        val badge = TextView(activity).apply {
            text = d.name.first().toString()
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Ui.contrastOn(d.accent))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(d.accent) }
        }
        row.addView(badge, lp(dp(44), dp(44)))

        val info = LinearLayout(activity).apply {
            orientation = VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        info.addView(TextView(activity).apply {
            text = d.name
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))
        info.addView(TextView(activity).apply {
            text = d.blurb
            textSize = 12f
            setTextColor(Ui.DIM)
            setPadding(0, dp(2), 0, dp(6))
        }, lp(MATCH, WRAP))
        val meta = LinearLayout(activity).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        meta.addView(TextView(activity).apply {
            text = "Package manager"
            textSize = 11f
            setTextColor(Ui.DIM)
        }, lp(WRAP, WRAP))
        meta.addView(TextView(activity).apply {
            text = d.packageManager
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Ui.TEXT)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = activity.rounded(Ui.KEY, 6)
        }, lp(WRAP, WRAP).apply { leftMargin = dp(8) })
        if (d.sizeHint != null) {
            meta.addView(TextView(activity).apply {
                text = "~" + d.sizeHint
                textSize = 11f
                setTextColor(Ui.DIM)
            }, lp(WRAP, WRAP).apply { leftMargin = dp(10) })
        }
        info.addView(meta, lp(MATCH, WRAP))
        row.addView(info, lp(0, WRAP, 1f))

        val check = ImageView(activity).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(Ui.ACCENT)
            visibility = View.INVISIBLE
            contentDescription = "Selected"
        }
        row.addView(check, lp(dp(24), dp(24)))

        cards[d.id] = row
        checks[d.id] = check
        return row
    }

    private fun select(d: Distro) {
        selected = d
        for ((id, row) in cards) {
            val on = id == d.id
            row.background = activity.card(Ui.SIDE, if (on) Ui.ACCENT else Ui.BORDER, if (on) 2 else 1, 12)
            checks.getValue(id).visibility = if (on) View.VISIBLE else View.INVISIBLE
        }
        updateInstall()
    }

    private fun updateInstall() {
        val d = selected
        if (d == null) {
            install.text = "Choose a distro to continue"
            install.setTextColor(Ui.DIM)
            install.background = activity.rounded(Ui.KEY, 10)
            install.isEnabled = false
        } else {
            install.text = "Install " + d.name
            install.setTextColor(Ui.contrastOn(Ui.ACCENT))
            install.background = activity.rounded(Ui.ACCENT, 10)
            install.isEnabled = true
        }
    }
}
