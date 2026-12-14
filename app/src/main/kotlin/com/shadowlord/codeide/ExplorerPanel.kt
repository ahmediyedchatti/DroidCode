package com.shadowlord.codeide

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class FileNode(val file: File, val depth: Int, var expanded: Boolean = false)

/** Flat list adapter that shows a folder tree; folders expand and collapse in place. */
class FileTreeAdapter(
    private val ctx: Context,
    private val onFile: (File) -> Unit,
) : RecyclerView.Adapter<FileTreeAdapter.VH>() {

    class VH(
        val row: LinearLayout,
        val chevron: ImageView,
        val icon: ImageView,
        val label: TextView,
    ) : RecyclerView.ViewHolder(row)

    private val items = ArrayList<FileNode>()
    private val expandedPaths = HashSet<String>()
    var root: File? = null
        private set
    var currentDir: File? = null
    private var selected: File? = null

    fun setRoot(dir: File, expanded: Collection<String> = emptyList()) {
        root = dir
        currentDir = dir
        selected = null
        expandedPaths.clear()
        expandedPaths.addAll(expanded)
        refresh()
    }

    /** The folders that are expanded in the tree. */
    fun expandedFolders() = ArrayList(expandedPaths)

    fun clear() {
        root = null
        currentDir = null
        selected = null
        expandedPaths.clear()
        items.clear()
        notifyDataSetChanged()
    }

    fun expandPath(dir: File) {
        if (dir != root) expandedPaths.add(dir.path)
    }

    fun refresh() {
        items.clear()
        root?.let { collect(it, 0, items) }
        notifyDataSetChanged()
    }

    private fun collect(dir: File, depth: Int, out: MutableList<FileNode>) {
        val kids = dir.listFiles() ?: return
        kids.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })).forEach { k ->
            val open = k.isDirectory && k.path in expandedPaths
            out.add(FileNode(k, depth, open))
            if (open) collect(k, depth + 1, out)
        }
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = RecyclerView.LayoutParams(MATCH, ctx.dp(32))
        }
        val chev = ImageView(ctx).apply {
            setColorFilter(Ui.DIM)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val icon = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val label = TextView(ctx).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Ui.TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(chev, lp(ctx.dp(16), ctx.dp(16)))
        row.addView(icon, lp(ctx.dp(16), ctx.dp(16)).apply { leftMargin = ctx.dp(6) })
        row.addView(label, lp(0, WRAP, 1f).apply { leftMargin = ctx.dp(6) })
        return VH(row, chev, icon, label)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val n = items[position]
        holder.row.setPadding(ctx.dp(8 + n.depth * 14), 0, ctx.dp(8), 0)
        holder.row.setBackgroundColor(if (n.file == selected) Ui.SELECTED else Color.TRANSPARENT)
        if (n.file.isDirectory) {
            holder.chevron.visibility = View.VISIBLE
            holder.chevron.setImageResource(if (n.expanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right)
            holder.icon.setImageResource(R.drawable.ic_folder)
            holder.icon.setColorFilter(Color.parseColor("#DCB67A"))
        } else {
            holder.chevron.visibility = View.INVISIBLE
            holder.icon.setImageResource(R.drawable.ic_file)
            holder.icon.setColorFilter(colorFor(n.file))
        }
        holder.label.text = n.file.name
        holder.row.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onRowClick(p)
        }
    }

    private fun onRowClick(p: Int) {
        val n = items[p]
        selected = n.file
        if (n.file.isDirectory) {
            currentDir = n.file
            if (n.expanded) {
                var end = p + 1
                while (end < items.size && items[end].depth > n.depth) end++
                for (i in 0 until (end - (p + 1))) items.removeAt(p + 1)
                n.expanded = false
                expandedPaths.remove(n.file.path)
            } else {
                val sub = ArrayList<FileNode>()
                n.expanded = true
                expandedPaths.add(n.file.path)
                collect(n.file, n.depth + 1, sub)
                items.addAll(p + 1, sub)
            }
            notifyDataSetChanged()
        } else {
            currentDir = n.file.parentFile
            notifyDataSetChanged()
            onFile(n.file)
        }
    }

    private fun colorFor(f: File): Int = when (f.extension.lowercase()) {
        "java" -> Color.parseColor("#E8884A")
        "kt", "kts" -> Color.parseColor("#A97BFF")
        "dart" -> Color.parseColor("#4EC9B0")
        "md" -> Color.parseColor("#9CDCFE")
        "xml", "html" -> Color.parseColor("#E37933")
        "py" -> Color.parseColor("#6BB5FF")
        "js", "json" -> Color.parseColor("#E5C07B")
        else -> Color.parseColor("#C5C5C5")
    }
}

/**
 * Explorer sidebar. Starts empty; the folder icon drops down Linux storage, every local drive and recent folders.
 * Choosing Linux storage or a drive is handled by [onChooseStorage] (it shows a folder picker).
 */
class ExplorerPanel(
    private val activity: Activity,
    private val onOpenFile: (File) -> Unit,
    private val onChooseStorage: (StorageChoice) -> Unit,
) : LinearLayout(activity) {

    private val treeAdapter = FileTreeAdapter(activity) { f -> onOpenFile(f) }
    private val rootTitle = TextView(activity)
    private val pathText = TextView(activity)
    private val pathDivider = activity.divider()
    private val emptyBox = LinearLayout(activity)
    var onRootChanged: ((File) -> Unit)? = null
    var onRootClosed: (() -> Unit)? = null

    /** Called when the person taps New project (header icon or the empty explorer). */
    var onNewProject: (() -> Unit)? = null

    /** The folder that is currently open, or null when nothing is open. */
    val root: File? get() = treeAdapter.root

    init {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Ui.SIDE)

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(4), 0)
        }
        header.addView(TextView(activity).apply {
            text = "EXPLORER"
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(Ui.DIM)
        }, lp(0, WRAP, 1f))
        header.addView(activity.iconButton(R.drawable.ic_plus, Ui.DIM, "New file") { newFile() }, lp(dp(40), dp(40)))
        header.addView(activity.iconButton(R.drawable.ic_new_project, Ui.DIM, "New project") { onNewProject?.invoke() }, lp(dp(40), dp(40)))
        header.addView(activity.iconButton(R.drawable.ic_folder, Ui.DIM, "Open folder") { showRootMenu(it) }, lp(dp(40), dp(40)))
        addView(header, lp(MATCH, dp(44)))

        rootTitle.textSize = 14f
        rootTitle.typeface = Typeface.DEFAULT_BOLD
        rootTitle.setTextColor(Ui.TEXT)
        rootTitle.setPadding(dp(16), dp(4), dp(16), dp(6))
        addView(rootTitle, lp(MATCH, WRAP))

        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = treeAdapter
        }

        // Shown while no folder is open
        emptyBox.orientation = LinearLayout.VERTICAL
        emptyBox.gravity = Gravity.CENTER
        emptyBox.setPadding(dp(20), dp(20), dp(20), dp(20))
        emptyBox.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_folder)
            setColorFilter(Ui.ICON)
        }, lp(dp(40), dp(40)))
        emptyBox.addView(TextView(activity).apply {
            text = "No folder opened"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }, lp(MATCH, WRAP))
        emptyBox.addView(TextView(activity).apply {
            text = "Open a folder from Linux storage or from this device."
            textSize = 12f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        }, lp(MATCH, WRAP))
        emptyBox.addView(TextView(activity).apply {
            text = "Open folder"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            setTextColor(Ui.contrastOn(Ui.ACCENT))
            background = activity.rounded(Ui.ACCENT, 8)
            setOnClickListener { showRootMenu(it) }
        }, lp(WRAP, dp(38)))
        emptyBox.addView(TextView(activity).apply {
            text = "New project"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            setTextColor(Ui.TEXT)
            background = activity.rounded(Ui.KEY, 8)
            setOnClickListener { onNewProject?.invoke() }
        }, lp(WRAP, dp(38)).apply { topMargin = dp(8) })

        val body = FrameLayout(activity)
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(emptyBox, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(body, lp(MATCH, 0, 1f))

        addView(pathDivider, lp(MATCH, 1))
        pathText.textSize = 11f
        pathText.setTextColor(Ui.DIM)
        pathText.maxLines = 2
        pathText.ellipsize = TextUtils.TruncateAt.MIDDLE
        pathText.setPadding(dp(16), dp(10), dp(16), dp(10))
        addView(pathText, lp(MATCH, WRAP))

        showRootState(false)
    }

    private fun showRootState(open: Boolean) {
        val v = if (open) View.VISIBLE else View.GONE
        rootTitle.visibility = v
        pathDivider.visibility = v
        pathText.visibility = v
        emptyBox.visibility = if (open) View.GONE else View.VISIBLE
    }

    fun expandedFolders() = treeAdapter.expandedFolders()

    /** Shows files that were added from outside the explorer, such as by a project generator. */
    fun refresh() = treeAdapter.refresh()

    fun setRoot(dir: File, expanded: Collection<String> = emptyList()) {
        treeAdapter.setRoot(dir, expanded)
        rootTitle.text = dir.name.ifEmpty { dir.path }
        pathText.text = dir.absolutePath
        showRootState(true)
        onRootChanged?.invoke(dir)
    }

    /** Closes the open folder and goes back to the empty state. */
    fun clearRoot() {
        treeAdapter.clear()
        showRootState(false)
        onRootClosed?.invoke()
    }

    /** The dropdown: Linux storage, every local drive, recent folders and (when one is open) Close folder. */
    fun showRootMenu(anchor: View) {
        val recents = Prefs.recentRoots(activity).map { File(it) }
            .filter { it.isDirectory && it != root }
            .take(5)
        StorageMenu.show(
            activity, anchor,
            hasRoot = root != null,
            recents = recents,
            onChoose = onChooseStorage,
            onRecent = { setRoot(it) },
            onClose = { clearRoot() },
        )
    }

    fun newFile() {
        val dir = treeAdapter.currentDir ?: treeAdapter.root
        if (dir == null) {
            Toast.makeText(activity, "Open a folder first", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(activity).apply {
            hint = "name.java   (end with / for a folder)"
            setSingleLine()
        }
        AlertDialog.Builder(activity)
            .setTitle("New in " + dir.name)
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) create(dir, name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun create(dir: File, name: String) {
        if (name.contains("..")) {
            Toast.makeText(activity, "Invalid name", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val target = File(dir, name.trimEnd('/'))
            if (name.endsWith("/")) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                target.createNewFile()
            }
            treeAdapter.expandPath(dir)
            treeAdapter.refresh()
            if (target.isFile) onOpenFile(target)
        } catch (e: Exception) {
            Toast.makeText(activity, "Could not create: " + e.message, Toast.LENGTH_LONG).show()
        }
    }
}
