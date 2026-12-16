package com.liuguang.player.player

import java.util.concurrent.ConcurrentHashMap

/**
 * Enforces hard constraints on detail-page resume preroll:
 * - At most 1 preroll active globally at any time.
 * - Each itemId is prerolled at most once per 10 minutes (cooldown).
 * - Leaving detail page or starting playback cancels & releases the active slot immediately.
 */
class ResumePrerollGuard(
    private val cooldownMs: Long = 10L * 60L * 1000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private var activeItemId: String? = null
    private val lastPrerollAt = ConcurrentHashMap<String, Long>()

    fun tryAcquire(itemId: String): Boolean {
        synchronized(lock) {
            if (activeItemId != null) return false
            val now = clockMs()
            val prev = lastPrerollAt[itemId]
            if (prev != null && (now - prev) < cooldownMs) {
                return false
            }
            activeItemId = itemId
            lastPrerollAt[itemId] = now
            return true
        }
    }

    fun release(itemId: String) {
        synchronized(lock) {
            if (activeItemId == itemId) {
                activeItemId = null
            }
        }
    }

    fun currentActiveItemId(): String? = synchronized(lock) { activeItemId }
}
