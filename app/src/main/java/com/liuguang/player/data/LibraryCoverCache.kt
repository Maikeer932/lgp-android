package com.liuguang.player.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 0.2.1.3 媒体库封面缺失兜底策略：
 * - 有服务器封面（ImageTags.Primary 非空）时直接返回，绝不发额外请求；
 * - 无服务器封面时，卡片滚到可见才发一次 Limit=1 请求，按 Thumb > Backdrop > Primary 取封面；
 * - 结果按 serverId + libraryId 缓存在本机 1 天，每个库最多请求 1 次。
 */
object LibraryCoverPolicy {
    const val CACHE_TTL_MS: Long = 24L * 60L * 60L * 1000L

    fun hasServerCover(view: EmbyItem): Boolean =
        !view.imageTags["Primary"].isNullOrBlank()

    fun buildFallbackCoverQueryParams(libraryId: String): Map<String, String> = linkedMapOf(
        "ParentId" to libraryId,
        "Recursive" to "true",
        "IncludeItemTypes" to "Movie,Series",
        "SortBy" to "DateCreated",
        "SortOrder" to "Descending",
        "Limit" to "1",
        "Fields" to "PrimaryImageAspectRatio",
        "EnableImageTypes" to "Thumb,Backdrop,Primary",
        "ImageTypeLimit" to "1",
    )

    /**
     * 兜底封面优先级：Thumb（横图）> Backdrop > Primary。
     */
    fun pickFallbackCoverUrl(
        item: EmbyItem,
        thumbUrlProvider: (EmbyItem) -> String?,
        backdropUrlProvider: (EmbyItem) -> String?,
        primaryUrlProvider: (EmbyItem) -> String?,
    ): String? {
        thumbUrlProvider(item)?.takeIf { it.isNotBlank() }?.let { return it }
        backdropUrlProvider(item)?.takeIf { it.isNotBlank() }?.let { return it }
        return primaryUrlProvider(item)?.takeIf { it.isNotBlank() }
    }
}

interface LibraryCoverCacheStore {
    fun get(serverId: String, libraryId: String, nowMs: Long = System.currentTimeMillis()): String?
    fun put(serverId: String, libraryId: String, url: String, nowMs: Long = System.currentTimeMillis())
}

class SharedPrefsLibraryCoverCache(
    private val prefs: SharedPreferences,
) : LibraryCoverCacheStore {

    override fun get(serverId: String, libraryId: String, nowMs: Long): String? {
        val key = cacheKey(serverId, libraryId)
        val savedAt = prefs.getLong("${key}_ts", 0L)
        if (savedAt <= 0L || (nowMs - savedAt) > LibraryCoverPolicy.CACHE_TTL_MS) {
            return null
        }
        return prefs.getString("${key}_url", null)?.takeIf { it.isNotBlank() }
    }

    override fun put(serverId: String, libraryId: String, url: String, nowMs: Long) {
        if (url.isBlank()) return
        val key = cacheKey(serverId, libraryId)
        prefs.edit()
            .putString("${key}_url", url)
            .putLong("${key}_ts", nowMs)
            .apply()
    }

    private fun cacheKey(serverId: String, libraryId: String): String = "${serverId}_${libraryId}"

    companion object {
        private const val PREFS_NAME = "lg_library_cover_cache"

        fun fromContext(context: Context): SharedPrefsLibraryCoverCache =
            SharedPrefsLibraryCoverCache(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }
}

/**
 * 协调媒体库封面兜底的按需请求与去重（同会话每个库最多请求 1 次）。
 */
class LibraryCoverFallbackController(
    private val cacheStore: LibraryCoverCacheStore,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val attemptedKeys = HashSet<String>()

    fun resolveCachedOrServerCover(
        serverId: String,
        view: EmbyItem,
        serverCoverUrlProvider: (EmbyItem) -> String?,
    ): String? {
        if (LibraryCoverPolicy.hasServerCover(view)) {
            return serverCoverUrlProvider(view)
        }
        return cacheStore.get(serverId, view.id, nowProvider())
    }

    fun needsNetworkFetch(serverId: String, view: EmbyItem): Boolean {
        if (LibraryCoverPolicy.hasServerCover(view)) return false
        val sessionKey = "$serverId:${view.id}"
        if (sessionKey in attemptedKeys) return false
        if (cacheStore.get(serverId, view.id, nowProvider()) != null) return false
        return true
    }

    suspend fun fetchIfNeeded(
        serverId: String,
        view: EmbyItem,
        fetcher: suspend (libraryId: String) -> String?,
    ): String? {
        if (LibraryCoverPolicy.hasServerCover(view)) return null
        val cached = cacheStore.get(serverId, view.id, nowProvider())
        if (cached != null) return cached
        val sessionKey = "$serverId:${view.id}"
        if (!attemptedKeys.add(sessionKey)) return null
        val url = runCatching { fetcher(view.id) }.getOrNull()?.takeIf { it.isNotBlank() }
        if (url != null) {
            cacheStore.put(serverId, view.id, url, nowProvider())
        }
        return url
    }
}
