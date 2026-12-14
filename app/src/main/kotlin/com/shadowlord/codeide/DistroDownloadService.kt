package com.shadowlord.codeide

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** Downloads and verifies a distro rootfs in the background, with a progress notification. */
class DistroDownloadService : Service() {
    private class Cancelled : IOException("Canceled")

    @Volatile private var cancelled = false
    private var worker: Thread? = null
    private val nm by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> cancelled = true
            ACTION_START -> {
                ensureChannel()
                // Must be called quickly after startForegroundService().
                startForeground(NOTIF_ID, progressNotification("Starting", "Preparing…", 0, true))
                val d = Catalog.byId(intent?.getStringExtra(EXTRA_ID))
                if (d == null || worker?.isAlive == true) {
                    if (worker?.isAlive != true) stopSelf()
                    return START_NOT_STICKY
                }
                cancelled = false
                worker = Thread { work(d) }.also { it.start() }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun work(d: Distro) {
        try {
            DownloadTracker.update(DownloadState(d, Phase.RESOLVING))
            notifyProgress(d, "Looking up the latest build…", 0, true)
            val r = Resolver.resolve(d)
            checkCancelled()

            val part = DistroStore.partial(this, d)
            val marker = File(part.path + ".url")
            if (marker.exists() && marker.readText() != r.url) part.delete()
            marker.writeText(r.url)

            download(d, r.url, part)

            DownloadTracker.update(DownloadState(d, Phase.VERIFYING, part.length(), part.length()))
            notifyProgress(d, "Verifying checksum…", 100, true)
            val actual = sha256(part)
            if (!actual.equals(r.sha256, ignoreCase = true)) {
                part.delete()
                marker.delete()
                throw IOException("Checksum mismatch. The file was corrupted or altered, so it was discarded.")
            }

            val out = DistroStore.archive(this, d)
            if (out.exists()) out.delete()
            if (!part.renameTo(out)) throw IOException("Could not save the downloaded file")
            marker.delete()

            DownloadTracker.update(DownloadState(d, Phase.DONE, out.length(), out.length()))
            finish(d, "${d.name} downloaded", "Tap to open DroidCode", true)
        } catch (e: Cancelled) {
            DistroStore.partial(this, d).delete()
            File(DistroStore.partial(this, d).path + ".url").delete()
            DownloadTracker.update(DownloadState(d, Phase.CANCELED))
            finish(d, null, null, false)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            DownloadTracker.update(DownloadState(d, Phase.FAILED, message = msg))
            finish(d, "Download failed", msg, false)
        }
    }

    private fun download(d: Distro, url: String, part: File) {
        var existing = if (part.exists()) part.length() else 0L
        val conn = Http.open(url, existing)
        try {
            val code = conn.responseCode
            val append: Boolean
            when (code) {
                206 -> append = true
                200 -> { existing = 0; append = false }
                else -> {
                    if (code == 416) part.delete()
                    throw IOException("The server answered HTTP $code. Try again.")
                }
            }
            val total = if (conn.contentLengthLong > 0) existing + conn.contentLengthLong else -1L
            if (total > 0 && filesDir.usableSpace < (total - existing) + 64L * 1024 * 1024) {
                throw IOException("Not enough free storage for this download")
            }
            var done = existing
            var lastPost = 0L
            conn.inputStream.use { ins ->
                FileOutputStream(part, append).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        checkCancelled()
                        val n = ins.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastPost > 400) {
                            lastPost = now
                            DownloadTracker.update(DownloadState(d, Phase.DOWNLOADING, done, total))
                            if (total > 0) {
                                notifyProgress(d, "${(done * 100 / total).toInt()}%  ·  ${fmtBytes(done)} of ${fmtBytes(total)}", (done * 100 / total).toInt(), false)
                            } else {
                                notifyProgress(d, fmtBytes(done), 0, true)
                            }
                        }
                    }
                }
            }
            DownloadTracker.update(DownloadState(d, Phase.DOWNLOADING, done, if (total > 0) total else done))
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                checkCancelled()
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun checkCancelled() { if (cancelled) throw Cancelled() }

    // ---------------------------------------------------------------- notifications

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun base(): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL).setContentIntent(open).setOnlyAlertOnce(true)
    }

    private fun progressNotification(title: String, text: String, pct: Int, indeterminate: Boolean): Notification {
        val cancel = PendingIntent.getService(
            this, 1,
            Intent(this, DistroDownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return base()
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setProgress(100, pct, indeterminate)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    private fun notifyProgress(d: Distro, text: String, pct: Int, indeterminate: Boolean) {
        nm.notify(NOTIF_ID, progressNotification("Downloading ${d.name}", text, pct, indeterminate))
    }

    /** Ends the foreground state, then leaves a final (dismissible) notification, or none if title is null. */
    private fun finish(d: Distro, title: String?, text: String?, ok: Boolean) {
        stopForeground(STOP_FOREGROUND_DETACH)
        if (title == null) {
            nm.cancel(NOTIF_ID)
        } else {
            nm.notify(
                NOTIF_ID,
                base()
                    .setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "com.shadowlord.codeide.DOWNLOAD_START"
        const val ACTION_CANCEL = "com.shadowlord.codeide.DOWNLOAD_CANCEL"
        const val EXTRA_ID = "distro_id"
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 7001

        fun start(ctx: Context, distroId: String) {
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, DistroDownloadService::class.java).setAction(ACTION_START).putExtra(EXTRA_ID, distroId),
            )
        }

        fun cancel(ctx: Context) {
            ctx.startService(Intent(ctx, DistroDownloadService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
