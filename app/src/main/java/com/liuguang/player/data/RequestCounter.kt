package com.liuguang.player.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class RequestCategory(val label: String) {
    VIEWS("Views"),
    RESUME("Resume"),
    LATEST("Latest"),
    ITEMS("Items"),
    ITEM_DETAIL("Item 详情"),
    PLAYBACK_INFO("PlaybackInfo"),
    PLAYING("Playing"),
    PROGRESS("Progress"),
    STOPPED("Stopped"),
    OTHER("其它"),
}

enum class PlaybackInfoReason(val label: String) {
    PREFETCH("预取"),
    START_PLAYBACK("起播"),
    RETRY_403("403 重试"),
    QUALITY_SWITCH("切画质重载"),
    OTHER("其它"),
}

data class RequestCounterSnapshot(
    val apiCounts: Map<RequestCategory, Int>,
    val imageNetworkCount: Int,
    val otherTopPaths: List<Pair<String, Int>> = emptyList(),
    val playbackInfoByReason: Map<PlaybackInfoReason, Int> = emptyMap(),
) {
    val totalApiCount: Int
        get() = apiCounts.values.sum()
}

private class ServerCounterBucket {
    val apiCounters = EnumMap<RequestCategory, AtomicInteger>(RequestCategory::class.java).apply {
        RequestCategory.entries.forEach { put(it, AtomicInteger(0)) }
    }
    val imageNetworkCounter = AtomicInteger(0)
    val otherPathCounters = ConcurrentHashMap<String, AtomicInteger>()
    val playbackInfoReasonCounters = EnumMap<PlaybackInfoReason, AtomicInteger>(PlaybackInfoReason::class.java).apply {
        PlaybackInfoReason.entries.forEach { put(it, AtomicInteger(0)) }
    }

    fun reset() {
        apiCounters.values.forEach { it.set(0) }
        imageNetworkCounter.set(0)
        otherPathCounters.clear()
        playbackInfoReasonCounters.values.forEach { it.set(0) }
    }
}

/**
 * Per-server counter for all network requests made through EmbyApiClient and OkHttp.
 * Image requests are tracked separately (Coil disk cache hits never hit OkHttp, so
 * they are automatically excluded). All diagnostics stay local and are never uploaded.
 */
class RequestCounter {
    private val buckets = ConcurrentHashMap<String, ServerCounterBucket>()

    private fun bucket(serverId: String): ServerCounterBucket {
        val key = serverId.ifBlank { DEFAULT_SERVER_ID }
        return buckets.computeIfAbsent(key) { ServerCounterBucket() }
    }

    fun recordUrl(url: String, method: String = "GET", serverId: String = DEFAULT_SERVER_ID) {
        val b = bucket(serverId)
        if (isImageUrl(url)) {
            b.imageNetworkCounter.incrementAndGet()
            return
        }
        val category = classifyApiUrl(url, method)
        b.apiCounters[category]?.incrementAndGet()
        if (category == RequestCategory.OTHER) {
            val normalized = normalizePathTemplate(url)
            b.otherPathCounters.computeIfAbsent(normalized) { AtomicInteger(0) }.incrementAndGet()
        }
    }

    fun recordPlaybackInfoReason(reason: PlaybackInfoReason, serverId: String = DEFAULT_SERVER_ID) {
        bucket(serverId).playbackInfoReasonCounters[reason]?.incrementAndGet()
    }

    fun recordOtherCustomLabel(label: String, serverId: String = DEFAULT_SERVER_ID) {
        if (label.isBlank()) return
        bucket(serverId).otherPathCounters.computeIfAbsent(label) { AtomicInteger(0) }.incrementAndGet()
    }

    fun recordCategory(category: RequestCategory, serverId: String = DEFAULT_SERVER_ID) {
        bucket(serverId).apiCounters[category]?.incrementAndGet()
    }

    fun recordImageNetwork(serverId: String = DEFAULT_SERVER_ID) {
        bucket(serverId).imageNetworkCounter.incrementAndGet()
    }

    fun countOf(category: RequestCategory, serverId: String = DEFAULT_SERVER_ID): Int =
        bucket(serverId).apiCounters[category]?.get() ?: 0

    fun imageNetworkCount(serverId: String = DEFAULT_SERVER_ID): Int =
        bucket(serverId).imageNetworkCounter.get()

    fun totalApiCount(serverId: String = DEFAULT_SERVER_ID): Int =
        bucket(serverId).apiCounters.values.sumOf { it.get() }

    fun snapshot(serverId: String = DEFAULT_SERVER_ID): RequestCounterSnapshot {
        val b = bucket(serverId)
        val map = LinkedHashMap<RequestCategory, Int>()
        RequestCategory.entries.forEach { cat ->
            map[cat] = b.apiCounters[cat]?.get() ?: 0
        }
        val topOthers = b.otherPathCounters.entries
            .map { it.key to it.value.get() }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            .take(10)
        val pbReasons = LinkedHashMap<PlaybackInfoReason, Int>()
        PlaybackInfoReason.entries.forEach { r ->
            pbReasons[r] = b.playbackInfoReasonCounters[r]?.get() ?: 0
        }
        return RequestCounterSnapshot(
            apiCounts = map,
            imageNetworkCount = b.imageNetworkCounter.get(),
            otherTopPaths = topOthers,
            playbackInfoByReason = pbReasons,
        )
    }

    fun reset(serverId: String = DEFAULT_SERVER_ID) {
        bucket(serverId).reset()
    }

    fun resetAll() {
        buckets.values.forEach { it.reset() }
    }

    companion object {
        const val DEFAULT_SERVER_ID = "default"

        private val FIXED_ITEM_SUBSEGMENTS = setOf(
            "resume", "latest", "counts", "filters", "filters2", "prefixes",
        )
        private val FIXED_VIDEO_SUBSEGMENTS = setOf(
            "activeencodings",
        )
        private val HEX_OR_UUID_REGEX = Regex("""^[0-9a-fA-F-]{16,}$""")
        private val DIGITS_REGEX = Regex("""^\d+$""")

        fun isImageUrl(url: String): Boolean {
            val path = extractPathLower(url)
            return path.contains("/images/") || path.contains("/lgroom/avatar/")
        }

        fun classifyApiUrl(url: String, method: String = "GET"): RequestCategory {
            val path = extractPathLower(url)
            return when {
                path.endsWith("/views") -> RequestCategory.VIEWS
                path.endsWith("/items/resume") || path.endsWith("/shows/nextup") -> RequestCategory.RESUME
                path.endsWith("/items/latest") -> RequestCategory.LATEST
                path.contains("/playbackinfo") -> RequestCategory.PLAYBACK_INFO
                path.endsWith("/sessions/playing/progress") -> RequestCategory.PROGRESS
                path.endsWith("/sessions/playing/stopped") -> RequestCategory.STOPPED
                path.endsWith("/sessions/playing") -> RequestCategory.PLAYING
                isItemDetailPath(path) -> RequestCategory.ITEM_DETAIL
                path.endsWith("/items") ||
                    path.endsWith("/episodes") ||
                    path.endsWith("/search/hints") -> RequestCategory.ITEMS
                else -> RequestCategory.OTHER
            }
        }

        /**
         * Normalizes dynamic ID path segments to `{id}` for local diagnostic grouping.
         * Example: `/Users/abc123/Items/def456` -> `/Users/{id}/Items/{id}`.
         */
        fun normalizePathTemplate(url: String): String {
            val rawPath = extractRawPath(url)
            if (rawPath.isEmpty()) return "/"
            val segments = rawPath.split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return "/"

            val out = ArrayList<String>(segments.size)
            for (i in segments.indices) {
                val seg = segments[i]
                val segLower = seg.lowercase()
                val prevLower = if (i > 0) segments[i - 1].lowercase() else ""
                val isId = when {
                    prevLower == "users" && segLower != "authenticatebyname" && segLower != "public" && segLower != "me" -> true
                    prevLower == "items" && segLower !in FIXED_ITEM_SUBSEGMENTS -> true
                    prevLower == "shows" && segLower != "nextup" && segLower != "upcoming" -> true
                    prevLower == "videos" && segLower !in FIXED_VIDEO_SUBSEGMENTS -> true
                    prevLower == "avatar" -> true
                    DIGITS_REGEX.matches(seg) -> true
                    HEX_OR_UUID_REGEX.matches(seg) -> true
                    else -> false
                }
                out.add(if (isId) "{id}" else seg)
            }
            return "/" + out.joinToString("/")
        }

        private fun isItemDetailPath(pathLower: String): Boolean {
            val marker = "/users/"
            val idx = pathLower.indexOf(marker)
            if (idx < 0) return false
            val afterUsers = pathLower.substring(idx + marker.length)
            val parts = afterUsers.split('/').filter { it.isNotEmpty() }
            if (parts.size != 3) return false
            if (parts[1] != "items") return false
            val itemSeg = parts[2]
            return itemSeg != "resume" && itemSeg != "latest"
        }

        private fun extractRawPath(url: String): String {
            val noQuery = url.substringBefore('?').substringBefore('#')
            val schemeIdx = noQuery.indexOf("://")
            val pathPart = if (schemeIdx >= 0) {
                val slashIdx = noQuery.indexOf('/', schemeIdx + 3)
                if (slashIdx >= 0) noQuery.substring(slashIdx) else ""
            } else {
                noQuery
            }
            return pathPart.trimEnd('/')
        }

        private fun extractPathLower(url: String): String = extractRawPath(url).lowercase()
    }
}

/**
 * Deduplicates concurrent identical requests (same key, typically full GET URL + serverId).
 * While the first request is in flight, any subsequent caller awaits its Deferred result
 * without issuing a duplicate network call.
 */
class InFlightRequestCoalescer {
    private val inFlight = ConcurrentHashMap<String, Deferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> execute(key: String, block: suspend () -> T): T {
        val created = CompletableDeferred<Any?>()
        val existing = inFlight.putIfAbsent(key, created)
        if (existing != null) {
            return existing.await() as T
        }
        return try {
            val result = block()
            created.complete(result)
            result
        } catch (t: Throwable) {
            created.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(key, created)
        }
    }
}
