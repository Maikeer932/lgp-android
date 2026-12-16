package com.liuguang.player.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class RouteProbeResult(
    val url: String,
    val index: Int,
    val latencyMs: Long?,
)

/**
 * Multi-route latency probe and failover selector:
 * - Probes each route once with /System/Info/Public at most once every 30 minutes.
 * - Picks the lowest-latency route automatically unless the user manually locked a route.
 * - Provides deterministic next-route failover on connection errors.
 */
object ServerRouteSelector {
    const val PROBE_INTERVAL_MS: Long = 30L * 60L * 1000L

    fun shouldProbeRoutes(
        profile: ServerProfile,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (profile.urls.size <= 1) return false
        if (profile.lockedUrlIndex != null) return false
        if (profile.lastLatencyCheckMs <= 0L) return true
        return (nowMs - profile.lastLatencyCheckMs) >= PROBE_INTERVAL_MS
    }

    /**
     * Probes all routes in parallel using [probeLatencyMs] (returning latency ms or null on failure)
     * and returns an updated [ServerProfile] pointing to the fastest reachable route.
     */
    suspend fun probeAndSelectFastest(
        profile: ServerProfile,
        nowMs: Long = System.currentTimeMillis(),
        probeLatencyMs: suspend (url: String) -> Long?,
    ): ServerProfile {
        if (profile.urls.isEmpty()) return profile
        val results = coroutineScope {
            profile.urls.mapIndexed { idx, url ->
                async {
                    val ms = runCatching { probeLatencyMs(url) }.getOrNull()
                    RouteProbeResult(url = url, index = idx, latencyMs = ms)
                }
            }.awaitAll()
        }
        val latencyMap = LinkedHashMap<String, Long>()
        results.forEach { r ->
            if (r.latencyMs != null && r.latencyMs >= 0L) {
                latencyMap[r.url.trimEnd('/')] = r.latencyMs
            }
        }
        val best = results
            .filter { it.latencyMs != null && it.latencyMs >= 0L }
            .minByOrNull { it.latencyMs!! }
        val nextIndex = if (profile.lockedUrlIndex != null) {
            profile.lockedUrlIndex.coerceIn(0, profile.urls.lastIndex)
        } else {
            best?.index ?: profile.activeUrlIndex.coerceIn(0, profile.urls.lastIndex)
        }
        return profile.copy(
            activeUrlIndex = nextIndex,
            lastLatencyCheckMs = nowMs,
            lastMeasuredLatencyMs = latencyMap,
        )
    }

    /**
     * Returns the next fallback route index after [failedIndex], or null if no other route exists
     * or the route is manually locked.
     */
    fun nextFailoverIndex(
        urlsCount: Int,
        failedIndex: Int,
        lockedIndex: Int? = null,
    ): Int? {
        if (urlsCount <= 1) return null
        if (lockedIndex != null) return null
        return (failedIndex + 1) % urlsCount
    }
}
