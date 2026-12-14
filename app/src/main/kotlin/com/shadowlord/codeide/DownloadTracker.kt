package com.shadowlord.codeide

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

enum class Phase { IDLE, RESOLVING, DOWNLOADING, VERIFYING, DONE, FAILED, CANCELED }

data class DownloadState(
    val distro: Distro? = null,
    val phase: Phase = Phase.IDLE,
    val done: Long = 0,
    val total: Long = 0,
    val message: String? = null,
) {
    val active get() = phase == Phase.RESOLVING || phase == Phase.DOWNLOADING || phase == Phase.VERIFYING
}

/** Process-wide download state. The service writes to it from a worker thread; views listen on the main thread. */
object DownloadTracker {
    @Volatile
    var state = DownloadState()
        private set

    private val listeners = CopyOnWriteArrayList<(DownloadState) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun update(s: DownloadState) {
        state = s
        main.post { listeners.forEach { it(state) } }
    }

    fun reset() = update(DownloadState())

    /** Call on the main thread. Delivers the current state immediately; returns a function that unsubscribes. */
    fun observe(l: (DownloadState) -> Unit): () -> Unit {
        listeners.add(l)
        l(state)
        return { listeners.remove(l) }
    }
}
