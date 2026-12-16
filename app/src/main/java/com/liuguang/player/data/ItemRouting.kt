package com.liuguang.player.data

sealed interface ItemDestination {
    data class Detail(val itemId: String) : ItemDestination
    data class Series(val seriesId: String, val title: String) : ItemDestination
    data class ListView(
        val parentId: String,
        val title: String,
        val listMode: String,
    ) : ItemDestination
}

object CategoryListMode {
    const val MOVIES = "movies"
    const val BOXSETS = "boxsets"
    const val TVSHOWS = "tvshows"
    const val MIXED = "mixed"
    const val BOXSET_CHILDREN = "boxset_children"
    const val FOLDER = "folder"
    const val GENRE = "genre"
    const val STUDIO = "studio"
    const val PERSON_MOVIES = "person_movies"

    fun fromCollectionType(collectionType: String?): String = when (collectionType?.lowercase()?.trim()) {
        "movies" -> MOVIES
        "boxsets" -> BOXSETS
        "tvshows" -> TVSHOWS
        else -> MIXED
    }
}

enum class HomeRowQueryKind {
    LATEST,
    TVSHOWS,
    MIXED_RECURSIVE,
}

/**
 * 首页行按库类型选查询策略 + 普通文件夹兜底判定（0.2.0 混合内容库修复）。
 */
object HomeRowQueryPolicy {
    private val NON_GENERIC_FOLDER_TYPES = setOf("boxset", "series", "season")

    fun resolveKind(collectionType: String?): HomeRowQueryKind = when (collectionType?.lowercase()?.trim()) {
        "movies", "boxsets" -> HomeRowQueryKind.LATEST
        "tvshows" -> HomeRowQueryKind.TVSHOWS
        else -> HomeRowQueryKind.MIXED_RECURSIVE
    }

    fun isGenericFolder(item: EmbyItem): Boolean {
        if (!item.isFolder) return false
        return item.type.trim().lowercase() !in NON_GENERIC_FOLDER_TYPES
    }

    /**
     * 返回结果中严格超过一半是普通文件夹（IsFolder=true 且非 BoxSet/Series/Season）时触发递归兜底。
     */
    fun isMajorityGenericFolders(items: List<EmbyItem>): Boolean {
        if (items.isEmpty()) return false
        val folderCount = items.count { isGenericFolder(it) }
        return folderCount * 2 > items.size
    }

    fun buildMixedHomeQueryParams(parentId: String, limit: Int = 16): Map<String, String> = linkedMapOf(
        "ParentId" to parentId,
        "Recursive" to "true",
        "IncludeItemTypes" to "Movie,Series",
        "SortBy" to "DateCreated",
        "SortOrder" to "Descending",
        "Limit" to limit.coerceAtLeast(1).toString(),
        "Fields" to "PrimaryImageAspectRatio",
        "EnableImageTypes" to "Primary,Thumb",
        "ImageTypeLimit" to "1",
        "EnableTotalRecordCount" to "false",
    )
}

object ItemNavigator {
    fun route(item: EmbyItem): ItemDestination = route(
        type = item.type,
        id = item.id,
        name = item.name,
        isFolder = item.isFolder,
        seriesId = item.seriesId,
        seriesName = item.seriesName,
    )

    fun route(hint: SearchHint): ItemDestination = route(
        type = hint.type,
        id = hint.resolvedId,
        name = hint.name,
        isFolder = hint.isFolder,
        seriesId = hint.seriesId,
        seriesName = hint.series,
    )

    fun route(
        type: String,
        id: String,
        name: String,
        isFolder: Boolean = false,
        seriesId: String? = null,
        seriesName: String? = null,
    ): ItemDestination {
        return when (type.trim().lowercase()) {
            "movie", "episode", "video" -> ItemDestination.Detail(id)
            "boxset" -> ItemDestination.ListView(
                parentId = id,
                title = name,
                listMode = CategoryListMode.BOXSET_CHILDREN,
            )
            "series" -> ItemDestination.Series(seriesId = id, title = name)
            "season" -> {
                val sid = seriesId?.trim().orEmpty()
                if (sid.isNotEmpty()) {
                    ItemDestination.Series(
                        seriesId = sid,
                        title = seriesName?.takeIf { it.isNotBlank() } ?: name,
                    )
                } else {
                    ItemDestination.ListView(
                        parentId = id,
                        title = name,
                        listMode = CategoryListMode.FOLDER,
                    )
                }
            }
            else -> {
                if (isFolder) {
                    ItemDestination.ListView(
                        parentId = id,
                        title = name,
                        listMode = CategoryListMode.FOLDER,
                    )
                } else {
                    ItemDestination.Detail(id)
                }
            }
        }
    }
}

enum class CategorySortOption(
    val label: String,
    val sortBy: String,
    val defaultDescending: Boolean = true,
    val supportsOrderToggle: Boolean = true,
) {
    DATE_CREATED("加入日期", "DateCreated", defaultDescending = true),
    TITLE("标题", "SortName", defaultDescending = false),
    IMDB_RATING("IMDb评分", "CommunityRating", defaultDescending = true),
    CRITIC_RATING("影评人评分", "CriticRating", defaultDescending = true),
    PRODUCTION_YEAR("出品年份", "ProductionYear,SortName", defaultDescending = true),
    PREMIERE_DATE("首映日期", "PremiereDate,SortName", defaultDescending = true),
    OFFICIAL_RATING("官方评级", "OfficialRating,SortName", defaultDescending = false),
    DATE_PLAYED("播放日期", "DatePlayed", defaultDescending = true),
    RUNTIME("播放时长", "Runtime", defaultDescending = true),
    BITRATE("比特率", "Bitrate", defaultDescending = true),
    SIZE("大小", "Size", defaultDescending = true),
    RANDOM("随机", "Random", defaultDescending = true, supportsOrderToggle = false);

    fun sortOrderParam(descending: Boolean): String = if (descending) "Descending" else "Ascending"
}

object CategoryQueryBuilder {
    fun buildQueryParams(
        parentId: String,
        listMode: String,
        startIndex: Int,
        limit: Int = 50,
        sortBy: String? = null,
        sortOrder: String? = null,
    ): Map<String, String> {
        val params = LinkedHashMap<String, String>()
        val safeStart = startIndex.coerceAtLeast(0)
        val normalizedMode = listMode.trim().lowercase()
        val effectiveSortBy = sortBy?.takeIf { it.isNotBlank() } ?: "DateCreated"
        val effectiveSortOrder = sortOrder?.takeIf { it.isNotBlank() } ?: "Descending"
        if (normalizedMode !in setOf(CategoryListMode.GENRE, CategoryListMode.STUDIO, CategoryListMode.PERSON_MOVIES)) {
            params["ParentId"] = parentId
        }
        params["StartIndex"] = safeStart.toString()
        params["Limit"] = limit.coerceAtLeast(1).toString()
        params["Fields"] = "PrimaryImageAspectRatio"
        params["EnableImageTypes"] = "Primary,Thumb"
        params["ImageTypeLimit"] = "1"
        if (safeStart > 0) {
            params["EnableTotalRecordCount"] = "false"
        }

        fun applySort() {
            params["SortBy"] = effectiveSortBy
            if (!effectiveSortBy.equals("Random", ignoreCase = true)) {
                params["SortOrder"] = effectiveSortOrder
            }
        }

        when (normalizedMode) {
            CategoryListMode.BOXSETS -> {
                // 0.4.6 女优馆/合集默认不传 SortBy，严格保持服务端按作品数量倒序编码的 SortName 顺序
                if (!sortBy.isNullOrBlank()) {
                    applySort()
                }
            }
            CategoryListMode.TVSHOWS -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Series"
                applySort()
            }
            CategoryListMode.MIXED -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie,Series"
                applySort()
            }
            CategoryListMode.BOXSET_CHILDREN -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie,Episode,Video"
                applySort()
            }
            CategoryListMode.FOLDER -> {
                // Direct children only, non-recursive; apply explicit user sort if chosen
                if (!sortBy.isNullOrBlank()) {
                    applySort()
                }
            }
            CategoryListMode.GENRE -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie"
                params["Genres"] = parentId
                applySort()
            }
            CategoryListMode.STUDIO -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie"
                params["Studios"] = parentId
                applySort()
            }
            CategoryListMode.PERSON_MOVIES -> {
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie,Series"
                params["PersonIds"] = parentId
                applySort()
            }
            else -> {
                // Default "movies"
                applySort()
                params["Recursive"] = "true"
                params["IncludeItemTypes"] = "Movie"
            }
        }
        return params
    }
}

object TvShowsHomeMerger {
    /**
     * Merges mixed Episode/Season/Series items returned by Items/Latest for a tvshows library
     * into unique Series items, preserving first-appearance order.
     */
    fun mergeLatest(items: List<EmbyItem>): List<EmbyItem> {
        val result = ArrayList<EmbyItem>()
        val indexBySeriesId = HashMap<String, Int>()

        for (item in items) {
            val typeLower = item.type.trim().lowercase()
            if (typeLower == "series") {
                val sid = item.id.trim()
                if (sid.isEmpty()) continue
                val existingIdx = indexBySeriesId[sid]
                if (existingIdx == null) {
                    indexBySeriesId[sid] = result.size
                    result.add(item)
                } else {
                    // Upgrade synthetic entry with real Series metadata while preserving order
                    result[existingIdx] = item
                }
            } else if (typeLower == "episode" || typeLower == "season") {
                val sid = item.seriesId?.trim().orEmpty()
                if (sid.isEmpty()) continue
                if (sid !in indexBySeriesId) {
                    val tags = item.seriesPrimaryImageTag
                        ?.takeIf { it.isNotBlank() }
                        ?.let { mapOf("Primary" to it) }
                        ?: emptyMap()
                    val merged = EmbyItem(
                        id = sid,
                        name = item.seriesName?.takeIf { it.isNotBlank() } ?: item.name,
                        type = "Series",
                        imageTags = tags,
                    )
                    indexBySeriesId[sid] = result.size
                    result.add(merged)
                }
            } else {
                // Fallback: keep as-is without duplicating
                val key = item.id.trim()
                if (key.isNotEmpty() && key !in indexBySeriesId) {
                    indexBySeriesId[key] = result.size
                    result.add(item)
                }
            }
        }
        return result
    }
}

object EpisodeNavigation {
    fun sortEpisodes(episodes: List<EmbyItem>): List<EmbyItem> =
        episodes.sortedWith(
            compareBy<EmbyItem>(
                { it.parentIndexNumber ?: 1 },
                { it.indexNumber ?: Int.MAX_VALUE },
                { it.name },
                { it.id },
            )
        )

    fun findNextEpisode(episodes: List<EmbyItem>, currentEpisodeId: String): EmbyItem? {
        if (currentEpisodeId.isBlank()) return null
        val sorted = sortEpisodes(episodes)
        val idx = sorted.indexOfFirst { it.id == currentEpisodeId }
        if (idx < 0 || idx + 1 >= sorted.size) return null
        return sorted[idx + 1]
    }
}
