package com.shadowlord.codeide

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Keeps the app process, and so the shell and its programs, alive while DroidCode is in the
 * background. The notification's Exit button ends the shell and closes the app.
 */
class TerminalService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Required right after startForegroundService(), whatever the action is.
        showNotification()
        if (intent?.action == ACTION_EXIT) exit()
        return START_NOT_STICKY
    }

    private fun exit() {
        Sessions.clearAll()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).appTasks.forEach { it.finishAndRemoveTask() }
        stopForeground(true)
        stopSelf()
    }

    private fun showNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
                NotificationChannel(CHANNEL, "Terminal", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val exit = PendingIntent.getService(
            this, 3,
            Intent(this, TerminalService::class.java).setAction(ACTION_EXIT),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = Sessions.count()
        val text = when {
            n == 0 -> "No terminals"
            n == 1 -> "1 terminal running"
            else -> "$n terminals running"
        }
        startForeground(
            NOTIF_ID,
            NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_terminal)
                .setContentTitle("DroidCode terminal")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(0, "Exit", exit)
                .build()
        )
    }

    companion object {
        const val ACTION_EXIT = "com.shadowlord.codeide.TERMINAL_EXIT"
        private const val CHANNEL = "terminal"
        private const val NOTIF_ID = 7002

        fun refresh(ctx: Context) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    ctx, Intent(ctx, TerminalService::class.java)
                )
            }
        }
    }
}
