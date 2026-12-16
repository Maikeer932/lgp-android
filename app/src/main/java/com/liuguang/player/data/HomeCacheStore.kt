package com.liuguang.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class HomeCacheData(
    val userId: String,
    val serverId: String = "gallery",
    val resumeItems: List<EmbyItem> = emptyList(),
    val views: List<EmbyItem> = emptyList(),
    val latestByViewId: Map<String, List<EmbyItem>> = emptyMap(),
    val showcaseItems: List<EmbyItem> = emptyList(),
    val showcaseBadges: Map<String, String> = emptyMap(),
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val libraryFingerprint: String = "",
    val sortKey: String = "",
)

object HomeRefreshPolicy {
    const val REFRESH_TTL_MS: Long = 30L * 60L * 1000L
    const val PROBE_INTERVAL_MS: Long = 5L * 60L * 1000L

    fun shouldAutoRefresh(
        hasInMemoryData: Boolean,
        lastRefreshSuccessMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!hasInMemoryData || lastRefreshSuccessMs <= 0L) return true
        return (nowMs - lastRefreshSuccessMs) >= REFRESH_TTL_MS
    }

    fun shouldProbeForChanges(
        lastProbeMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (lastProbeMs <= 0L) return true
        return (nowMs - lastProbeMs) >= PROBE_INTERVAL_MS
    }

    /**
     * When returning to Home with fresh cache (< 30 min):
     * - If returning from Playback -> refresh Resume only (1 request).
     * - Otherwise -> 0 requests.
     */
    fun shouldRefreshResumeOnlyOnCacheHit(returningFromPlayback: Boolean): Boolean =
        returningFromPlayback
}

class HomeCacheStore(context: Context) {
    private val filesDir = context.applicationContext.filesDir
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val memoryByServer = ConcurrentHashMap<String, HomeCacheData>()
    private val lastRefreshByServer = ConcurrentHashMap<String, Long>()
    private val lastProbeByServer = ConcurrentHashMap<String, Long>()

    fun getLastProbeMs(serverId: String = "gallery"): Long = lastProbeByServer[serverId] ?: 0L

    fun markProbeNow(serverId: String = "gallery", nowMs: Long = System.currentTimeMillis()) {
        lastProbeByServer[serverId] = nowMs
    }

    private fun cacheFileFor(serverId: String): File {
        val safe = serverId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
        return File(filesDir, "home_cache_$safe.json")
    }

    fun getMemoryCache(userId: String, serverId: String = "gallery"): HomeCacheData? {
        val mem = memoryByServer[serverId] ?: return null
        return if (mem.userId == userId) mem else null
    }

    fun getLastRefreshSuccessMs(userId: String, serverId: String = "gallery"): Long {
        val mem = memoryByServer[serverId] ?: return 0L
        return if (mem.userId == userId) (lastRefreshByServer[serverId] ?: 0L) else 0L
    }

    fun updateMemory(data: HomeCacheData, markRefreshSuccess: Boolean = false) {
        memoryByServer[data.serverId] = data
        if (markRefreshSuccess) {
            lastRefreshByServer[data.serverId] = System.currentTimeMillis()
        }
    }

    fun loadSync(userId: String, serverId: String = "gallery"): HomeCacheData? {
        getMemoryCache(userId, serverId)?.let { return it }
        val file = cacheFileFor(serverId)
        val fallbackLegacy = if (serverId == "gallery" && !file.exists()) {
            File(filesDir, "home_cache.json")
        } else {
            file
        }
        if (!fallbackLegacy.exists()) return null
        return try {
            val data = json.decodeFromString<HomeCacheData>(fallbackLegacy.readText())
                .copy(serverId = serverId)
            if (data.userId == userId) {
                memoryByServer[serverId] = data
                data
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun save(data: HomeCacheData, markRefreshSuccess: Boolean = false) =
        withContext(Dispatchers.IO) {
            updateMemory(data, markRefreshSuccess = markRefreshSuccess)
            try {
                val target = cacheFileFor(data.serverId)
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(json.encodeToString(data))
                if (!tmp.renameTo(target)) {
                    target.writeText(tmp.readText())
                    tmp.delete()
                }
            } catch (_: Exception) {
            }
        }

    fun sizeBytes(): Long {
        val files = filesDir.listFiles { _, name ->
            name == "home_cache.json" || (name.startsWith("home_cache_") && name.endsWith(".json"))
        } ?: return 0L
        return files.sumOf { it.length() }
    }

    fun clearForServer(serverId: String) {
        memoryByServer.remove(serverId)
        lastRefreshByServer.remove(serverId)
        try {
            cacheFileFor(serverId).delete()
        } catch (_: Exception) {
        }
    }

    fun clear() {
        memoryByServer.clear()
        lastRefreshByServer.clear()
        try {
            filesDir.listFiles { _, name ->
                name == "home_cache.json" || (name.startsWith("home_cache_") && name.endsWith(".json"))
            }?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }
}
