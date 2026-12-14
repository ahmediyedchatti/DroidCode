package com.shadowlord.codeide

import android.app.Activity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.io.File

/**
 * Pick one folder: tap a folder to go in, ".." to go up, "New folder" to create one, then "Open this folder".
 * With [bound] the user cannot leave that folder (a drive, or the Linux home). [title] names that top folder.
 */
object FolderPicker {

    fun show(
        activity: Activity,
        start: File,
        bound: File? = null,
        title: String? = null,
        onPick: (File) -> Unit,
    ) {
        var dir: File = if (start.isDirectory && start.listFiles() != null) start else (bound ?: activity.filesDir)
        var folders: List<File> = emptyList()
        val names = ArrayList<String>()
        val rows = ArrayAdapter(activity, android.R.layout.simple_list_item_1, names)
        val list = ListView(activity).apply { adapter = rows }
        val pathView = TextView(activity).apply {
            textSize = 12f
            setPadding(activity.dp(20), activity.dp(8), activity.dp(20), activity.dp(8))
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(pathView, lp(MATCH, WRAP))
            addView(list, lp(MATCH, (activity.resources.displayMetrics.heightPixels * 0.45f).toInt()))
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Choose a folder")
            .setView(box)
            .setPositiveButton("Open this folder") { _, _ -> onPick(dir) }
            .setNeutralButton("New folder", null)
            .setNegativeButton("Cancel", null)
            .create()

        fun hasUp(): Boolean = dir.parentFile != null && (bound == null || dir.path != bound.path)

        /** Lists [target]'s sub-folders. Stays where it is if [target] cannot be read. */
        fun enter(target: File) {
            val kids = target.listFiles()
            if (kids == null) {
                Toast.makeText(activity, "Can't read this folder", Toast.LENGTH_SHORT).show()
                return
            }
            dir = target
            folders = kids.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            names.clear()
            if (hasUp()) names.add("..")
            folders.forEach { names.add(it.name + "/") }
            rows.notifyDataSetChanged()
            list.setSelection(0)
            pathView.text = if (bound != null && title != null) title + target.path.removePrefix(bound.path) else target.path
        }

        list.setOnItemClickListener { _, _, position, _ ->
            val up = hasUp()
            if (up && position == 0) {
                dir.parentFile?.let { enter(it) }
            } else {
                folders.getOrNull(position - if (up) 1 else 0)?.let { enter(it) }
            }
        }

        fun newFolder() {
            val input = EditText(activity).apply {
                hint = "Folder name"
                setSingleLine()
            }
            AlertDialog.Builder(activity)
                .setTitle("New folder")
                .setView(input)
                .setPositiveButton("Create") { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isEmpty() || name.contains('/') || name == "." || name == "..") {
                        Toast.makeText(activity, "Invalid name", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    val f = File(dir, name)
                    if (f.isDirectory || f.mkdirs()) enter(f)
                    else Toast.makeText(activity, "Could not create the folder", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        enter(dir)
        dialog.show()
        // Set after show() so tapping it does not close the dialog.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { newFolder() }
    }
}
