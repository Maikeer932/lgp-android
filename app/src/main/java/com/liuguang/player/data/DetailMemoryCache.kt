package com.liuguang.player.data

/**
 * Bounded in-memory LRU cache for item details (last 20 items) so returning from PlayerActivity
 * or surviving an Activity recreation renders immediately without a full-page spinner.
 */
class DetailMemoryCache(
    private val maxEntries: Int = 20,
) {
    private val map = object : LinkedHashMap<String, EmbyItem>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EmbyItem>?): Boolean {
            return size > maxEntries
        }
    }

    private fun key(itemId: String, serverId: String): String = "$serverId::$itemId"

    @Synchronized
    fun get(itemId: String, serverId: String = "default"): EmbyItem? = map[key(itemId, serverId)]

    @Synchronized
    fun put(item: EmbyItem, serverId: String = "default") {
        if (item.id.isNotBlank()) {
            map[key(item.id, serverId)] = item
        }
    }

    @Synchronized
    fun clearForServer(serverId: String) {
        val prefix = "$serverId::"
        val it = map.entries.iterator()
        while (it.hasNext()) {
            if (it.next().key.startsWith(prefix)) it.remove()
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/**
 * Bounded in-memory LRU cache for Series episode lists (last 10 series), so DetailScreen
 * and PlayerActivity auto-next-episode do not issue redundant /Shows/{id}/Episodes requests.
 */
class SeriesEpisodesMemoryCache(
    private val maxEntries: Int = 10,
) {
    private val map = object : LinkedHashMap<String, List<EmbyItem>>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<EmbyItem>>?): Boolean {
            return size > maxEntries
        }
    }

    private fun key(seriesId: String, serverId: String): String = "$serverId::$seriesId"

    @Synchronized
    fun get(seriesId: String, serverId: String = "default"): List<EmbyItem>? =
        map[key(seriesId, serverId)]

    @Synchronized
    fun put(seriesId: String, episodes: List<EmbyItem>, serverId: String = "default") {
        if (seriesId.isNotBlank()) {
            map[key(seriesId, serverId)] = episodes
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/**
 * Bounded in-memory LRU preview cache (last 50 items) populated when tapping any card in Home,
 * Category, Series, or Search so DetailScreen renders header/poster/play immediately without
 * a full-screen spinner while the full detail request completes in the background.
 */
class ItemPreviewCache(
    private val maxEntries: Int = 50,
) {
    private val map = object : LinkedHashMap<String, EmbyItem>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EmbyItem>?): Boolean {
            return size > maxEntries
        }
    }

    private fun key(itemId: String, serverId: String): String = "$serverId::$itemId"

    @Synchronized
    fun get(itemId: String, serverId: String = "default"): EmbyItem? = map[key(itemId, serverId)]

    @Synchronized
    fun put(item: EmbyItem, serverId: String = "default") {
        if (item.id.isNotBlank()) {
            map[key(item.id, serverId)] = item
        }
    }

    @Synchronized
    fun putHint(hint: SearchHint, serverId: String = "default") {
        val id = hint.resolvedId
        if (id.isBlank()) return
        val synthetic = EmbyItem(
            id = id,
            name = hint.name,
            type = hint.type,
            isFolder = hint.isFolder,
            seriesId = hint.seriesId,
            seriesName = hint.series,
            runTimeTicks = hint.runTimeTicks,
            productionYear = hint.productionYear,
        )
        map[key(id, serverId)] = synthetic
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}
