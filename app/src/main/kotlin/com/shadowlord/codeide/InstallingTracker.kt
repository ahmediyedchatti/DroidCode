package com.shadowlord.codeide

/** Tracks active language package installation state to prevent stuck states or concurrent lock collisions. */
object InstallingTracker {
    @Volatile
    private var activePackName: String? = null
    @Volatile
    private var activeStartTime: Long = 0L

    fun isInstalling(packName: String): Boolean {
        checkTimeout()
        return activePackName == packName
    }

    fun hasActiveInstallation(): Boolean {
        checkTimeout()
        return activePackName != null
    }

    fun currentInstallingPack(): String? {
        checkTimeout()
        return activePackName
    }

    fun markInstalling(packName: String) {
        activePackName = packName
        activeStartTime = System.currentTimeMillis()
    }

    fun markDone(packName: String? = null) {
        if (packName == null || activePackName == packName) {
            activePackName = null
            activeStartTime = 0L
        }
    }

    fun reset() {
        activePackName = null
        activeStartTime = 0L
    }

    private fun checkTimeout() {
        // Automatically reset if an installation has been pending for over 3 minutes
        if (activePackName != null && System.currentTimeMillis() - activeStartTime > 180_000) {
            reset()
        }
    }
}
