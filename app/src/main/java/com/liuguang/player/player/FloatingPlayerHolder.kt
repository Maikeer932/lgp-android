package com.liuguang.player.player

/**
 * Holds an active [PlayerController] session across transitions between
 * [com.liuguang.player.ui.player.PlayerActivity] and [FloatingPlayerService]
 * so switching to/from the large floating window is seamless without re-buffering.
 */
object FloatingPlayerHolder {

    data class FloatingSession(
        val controller: PlayerController,
        val itemId: String,
        val seriesId: String?,
        val title: String,
        val mediaSourceId: String,
        val playSessionId: String,
        val isTranscoding: Boolean,
        val baseSpeed: Double,
        val doubleTapSeekSec: Int,
        val aspectMode: VideoAspectMode = VideoAspectMode.FIT,
        val fullscreenAspect: Double = 0.0,
        val onReportProgress: ((posSec: Double, isPaused: Boolean) -> Unit)? = null,
        val onReportStopped: ((posSec: Double) -> Unit)? = null,
    )

    private val lock = Any()

    @Volatile
    private var activeSession: FloatingSession? = null

    @Volatile
    private var returningSession: FloatingSession? = null

    fun setActive(session: FloatingSession) {
        synchronized(lock) {
            activeSession = session
            returningSession = null
        }
    }

    fun getActive(): FloatingSession? = synchronized(lock) { activeSession }

    fun clearActive(session: FloatingSession? = null) {
        synchronized(lock) {
            if (session == null || activeSession === session) {
                activeSession = null
            }
        }
    }

    fun stageForReturn(session: FloatingSession) {
        synchronized(lock) {
            if (activeSession === session) {
                activeSession = null
            }
            returningSession = session
        }
    }

    fun takeReturning(expectedItemId: String): FloatingSession? {
        synchronized(lock) {
            val s = returningSession ?: return null
            if (s.itemId != expectedItemId) return null
            returningSession = null
            return s
        }
    }

    fun hasActive(): Boolean = synchronized(lock) { activeSession != null }
}
