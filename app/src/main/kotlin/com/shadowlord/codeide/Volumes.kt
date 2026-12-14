package com.shadowlord.codeide

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException

/** One storage drive of the device: built-in storage, an SD card, a USB drive... */
class Volume(
    val label: String,
    val root: File,
    val removable: Boolean,
    val primary: Boolean,
)

object Volumes {
    /** Every mounted drive, built-in storage first. Uses only public APIs. */
    fun list(ctx: Context): List<Volume> {
        val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val found = LinkedHashMap<String, Volume>()

        fun add(root: File) {
            val key = try { root.canonicalPath } catch (e: IOException) { root.path }
            if (found.containsKey(key) || !root.isDirectory) return
            val v = try { sm.getStorageVolume(root) } catch (e: Exception) { null }
            if (v != null && v.state != Environment.MEDIA_MOUNTED && v.state != Environment.MEDIA_MOUNTED_READ_ONLY) return
            val primary = v?.isPrimary ?: (key == Environment.getExternalStorageDirectory().path)
            val removable = v?.isRemovable ?: !primary
            val label = if (primary) {
                "Internal storage"
            } else {
                v?.getDescription(ctx)?.takeIf { it.isNotBlank() }
                    ?: (if (removable) "SD card or USB drive" else root.name)
            }
            found[key] = Volume(label, root, removable, primary)
        }

        // 1) The built-in shared storage
        add(Environment.getExternalStorageDirectory())
        // 2) Every drive that has an app folder: cut ".../Android/data/<package>/files" back to the drive root
        for (f in ContextCompat.getExternalFilesDirs(ctx, null)) {
            val path = f?.path ?: continue
            val i = path.indexOf("/Android/data")
            if (i > 0) add(File(path.substring(0, i)))
        }
        // 3) Android 11+: drives the system exposes directly (for example USB sticks)
        if (Build.VERSION.SDK_INT >= 30) {
            for (v in sm.storageVolumes) v.directory?.let { add(it) }
        }
        return found.values.sortedWith(compareBy<Volume>({ !it.primary }, { it.label.lowercase() }))
    }
}
