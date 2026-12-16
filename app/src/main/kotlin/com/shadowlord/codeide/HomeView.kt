package com.shadowlord.codeide

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

class HomeActions(
    val newFile: () -> Unit,
    val newProject: () -> Unit,
    val openFolder: (View) -> Unit,
    val cloneRepository: () -> Unit,
    val openTerminal: () -> Unit,
    val extensions: () -> Unit,
    val chooseDistro: () -> Unit,
    val openFile: (File) -> Unit,
)

/** The page shown when no file is open: quick actions, the Linux environment status and recent files. */
class HomeView(
    private val activity: Activity,
    private val tablet: Boolean,
    private val actions: HomeActions,
) : ScrollView(activity) {

    private val recentBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    init {
        setBackgroundColor(Ui.BG)
        isFillViewport = true
        val side = if (tablet) dp(64) else dp(20)
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, dp(28), side, dp(24))
        }
        col.addView(TextView(activity).apply {
            text = "DroidCode"
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.STRONG)
        }, lp(MATCH, WRAP))
        col.addView(TextView(activity).apply {
            text = "A code editor with a real Linux shell, on your device."
            textSize = 14f
            setTextColor(Ui.DIM)
            setPadding(0, dp(4), 0, dp(20))
        }, lp(MATCH, WRAP))

        col.addView(section("START"))
        col.addView(actionRow(R.drawable.ic_plus, "New file…") { actions.newFile() }, lp(MATCH, dp(44)))
        col.addView(actionRow(R.drawable.ic_new_project, "New project…") { actions.newProject() }, lp(MATCH, dp(44)))
        col.addView(actionRow(R.drawable.ic_folder, "Open folder…", withAnchor = actions.openFolder), lp(MATCH, dp(44)))
        col.addView(actionRow(R.drawable.ic_git, "Clone repository…") { actions.cloneRepository() }, lp(MATCH, dp(44)))
        col.addView(actionRow(R.drawable.ic_terminal, "Open terminal") { actions.openTerminal() }, lp(MATCH, dp(44)))
        col.addView(actionRow(R.drawable.ic_extensions, "Extensions and themes") { actions.extensions() }, lp(MATCH, dp(44)))

        col.addView(section("LINUX ENVIRONMENT"))
        col.addView(EnvironmentCard(activity, actions.chooseDistro), lp(MATCH, WRAP))

        col.addView(section("RECENT"))
        col.addView(recentBox, lp(MATCH, WRAP))

        addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        refresh()
    }

    fun refresh() {
        recentBox.removeAllViews()
        val files = Prefs.recent(activity).map { File(it) }.filter { it.isFile }.take(6)
        if (files.isEmpty()) {
            recentBox.addView(TextView(activity).apply {
                text = "No recent files yet."
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, dp(6), 0, dp(6))
            })
            return
        }
        for (f in files) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                setBackgroundResource(activity.rippleRes())
                setOnClickListener { actions.openFile(f) }
            }
            row.addView(TextView(activity).apply {
                text = f.name
                textSize = 14f
                setTextColor(Ui.ACCENT)
            })
            row.addView(TextView(activity).apply {
                text = f.parent ?: ""
                textSize = 11f
                setTextColor(Ui.DIM)
                maxLines = 1
            })
            recentBox.addView(row, lp(MATCH, WRAP))
        }
    }

    private fun section(label: String) = TextView(activity).apply {
        text = label
        textSize = 11f
        letterSpacing = 0.1f
        setTextColor(Ui.DIM)
        setPadding(0, dp(20), 0, dp(8))
    }

    private fun actionRow(
        icon: Int,
        label: String,
        withAnchor: ((View) -> Unit)? = null,
        onClick: (() -> Unit)? = null,
    ): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundResource(activity.rippleRes())
        addView(ImageView(activity).apply { setImageResource(icon); setColorFilter(Ui.ACCENT) }, lp(dp(24), dp(24)))
        addView(TextView(activity).apply {
            text = label
            textSize = 14f
            setTextColor(Ui.TEXT)
            setPadding(dp(14), 0, 0, 0)
        }, lp(WRAP, WRAP))
        setOnClickListener { if (withAnchor != null) withAnchor(it) else onClick?.invoke() }
    }
}

/** Shows the chosen distro and its download progress; offers to pick or retry when needed. */
class EnvironmentCard(activity: Activity, private val chooseDistro: () -> Unit) : DownloadObserverView(activity) {
    private val title = TextView(activity)
    private val detail = TextView(activity)
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val button = TextView(activity)

    init {
        orientation = VERTICAL
        background = activity.card(Ui.SIDE, Ui.BORDER, 1, 12)
        setPadding(dp(14), dp(12), dp(14), dp(12))

        title.textSize = 15f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(Ui.STRONG)
        detail.textSize = 12f
        detail.setTextColor(Ui.DIM)
        detail.setPadding(0, dp(2), 0, dp(8))
        styleBar(bar)
        button.textSize = 12f
        button.gravity = Gravity.CENTER
        button.typeface = Typeface.DEFAULT_BOLD
        button.setPadding(dp(14), 0, dp(14), 0)
        button.setTextColor(Ui.contrastOn(Ui.ACCENT))
        button.background = activity.rounded(Ui.ACCENT, 8)

        addView(title, lp(MATCH, WRAP))
        addView(detail, lp(MATCH, WRAP))
        addView(bar, lp(MATCH, dp(4)).apply { bottomMargin = dp(8) })
        addView(button, lp(WRAP, dp(32)))
    }

    override fun render(s: DownloadState) {
        val chosen = Catalog.byId(Prefs.distro(activity))
        bar.visibility = View.GONE
        button.visibility = View.VISIBLE
        button.setOnClickListener { chooseDistro() }
        when {
            s.active || s.phase == Phase.FAILED -> {
                val (t, d) = describe(s)
                title.text = t
                detail.text = d
                applyBar(bar, s)
                button.text = if (s.phase == Phase.FAILED) "Retry" else "Cancel"
                button.setOnClickListener { primaryAction() }
            }
            chosen != null && DistroStore.isDownloaded(activity, chosen) -> {
                val installed = Linux.ready(activity) != null
                title.text = chosen.name + if (installed) " installed" else " downloaded"
                detail.text = "Package manager: ${chosen.packageManager}. " +
                    if (installed) "The terminal runs inside it." else "It is unpacked when the terminal opens."
                button.text = "Choose another"
            }
            chosen != null -> {
                title.text = chosen.name
                detail.text = "Not downloaded yet."
                button.text = "Download"
                button.setOnClickListener { DistroDownloadService.start(activity, chosen.id) }
            }
            else -> {
                title.text = "No Linux environment yet"
                detail.text = "Pick a distro to get apt, git, a JDK and more. You can keep coding while it downloads."
                button.text = "Choose a distro"
            }
        }
    }
}
