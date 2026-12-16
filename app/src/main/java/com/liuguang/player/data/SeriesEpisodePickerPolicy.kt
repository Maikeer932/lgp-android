package com.liuguang.player.data

enum class SeriesPlayActionKind {
    CONTINUE,
    PLAY_FIRST,
    REPLAY_FIRST,
}

data class SeriesPrimaryAction(
    val episode: EmbyItem,
    val kind: SeriesPlayActionKind,
    val label: String,
)

data class EpisodePageRange(
    val label: String,
    val startIndex: Int,
    val endExclusive: Int,
)

/**
 * 番剧选集页与播放页选集共享纯逻辑（0.2.0 番剧选集改造）。
 */
object SeriesEpisodePickerPolicy {
    const val DEFAULT_PAGE_SIZE = 30

    /**
     * 决定番剧页主按钮（继续播放 / 播放 / 重新播放）对应的目标分集：
     * 1. 优先选最近在看、未看完的一集（played != true 且 playbackPositionTicks >= 1s，多集取靠后的一集）；
     * 2. 若无进行中进度但已看完部分集，则选最后一个已看完集之后的第一个未看集（“继续播放 第 N 集”）；
     * 3. 都没看过 -> 第 1 集（“播放 第 N 集”）；
     * 4. 全看完 -> 第 1 集（“重新播放 第 N 集”）。
     */
    fun resolvePrimaryAction(episodes: List<EmbyItem>): SeriesPrimaryAction? {
        if (episodes.isEmpty()) return null
        val sorted = EpisodeNavigation.sortEpisodes(episodes)

        val inProgress = sorted.lastOrNull { ep ->
            ep.userData?.played != true &&
                (ep.userData?.playbackPositionTicks ?: 0L) >= TimeTicks.TICKS_PER_SECOND
        }
        if (inProgress != null) {
            return SeriesPrimaryAction(
                episode = inProgress,
                kind = SeriesPlayActionKind.CONTINUE,
                label = "继续播放 ${formatEpisodeNumberLabel(inProgress, sorted.indexOf(inProgress) + 1)}",
            )
        }

        val allPlayed = sorted.all { it.userData?.played == true }
        if (allPlayed) {
            val first = sorted.first()
            return SeriesPrimaryAction(
                episode = first,
                kind = SeriesPlayActionKind.REPLAY_FIRST,
                label = "重新播放 ${formatEpisodeNumberLabel(first, 1)}",
            )
        }

        val lastPlayedIdx = sorted.indexOfLast { it.userData?.played == true }
        if (lastPlayedIdx >= 0) {
            val nextUnplayed = sorted.drop(lastPlayedIdx + 1).firstOrNull { it.userData?.played != true }
                ?: sorted.firstOrNull { it.userData?.played != true }
                ?: sorted.first()
            val fallbackOrdinal = sorted.indexOf(nextUnplayed).coerceAtLeast(0) + 1
            return SeriesPrimaryAction(
                episode = nextUnplayed,
                kind = SeriesPlayActionKind.CONTINUE,
                label = "继续播放 ${formatEpisodeNumberLabel(nextUnplayed, fallbackOrdinal)}",
            )
        }

        val first = sorted.first()
        return SeriesPrimaryAction(
            episode = first,
            kind = SeriesPlayActionKind.PLAY_FIRST,
            label = "播放 ${formatEpisodeNumberLabel(first, 1)}",
        )
    }

    /**
     * 当单季集数超过 [pageSize]（默认 30）时，切分为“1-30 / 31-60 …”分段；不超过时返回空列表。
     */
    fun buildPageRanges(totalCount: Int, pageSize: Int = DEFAULT_PAGE_SIZE): List<EpisodePageRange> {
        val safePageSize = pageSize.coerceAtLeast(1)
        if (totalCount <= safePageSize) return emptyList()
        val result = ArrayList<EpisodePageRange>()
        var start = 0
        while (start < totalCount) {
            val end = (start + safePageSize).coerceAtMost(totalCount)
            result.add(
                EpisodePageRange(
                    label = "${start + 1}-$end",
                    startIndex = start,
                    endExclusive = end,
                ),
            )
            start = end
        }
        return result
    }

    /**
     * 播放页选集优先复用内存分集缓存（0 请求）；仅未命中时才发请求并回填缓存。
     */
    suspend fun loadEpisodesUsingCache(
        seriesId: String,
        serverId: String,
        cache: SeriesEpisodesMemoryCache,
        fetcher: suspend () -> List<EmbyItem>,
    ): List<EmbyItem> {
        val cached = cache.get(seriesId, serverId)
        if (!cached.isNullOrEmpty()) return cached
        val fetched = EpisodeNavigation.sortEpisodes(fetcher())
        if (fetched.isNotEmpty()) {
            cache.put(seriesId, fetched, serverId)
        }
        return fetched
    }

    fun formatEpisodeNumberLabel(episode: EmbyItem, fallbackOrdinal: Int): String {
        val num = episode.indexNumber ?: fallbackOrdinal
        return "第 $num 集"
    }
}
