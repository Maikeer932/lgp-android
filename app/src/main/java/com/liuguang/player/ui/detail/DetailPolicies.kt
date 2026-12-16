package com.liuguang.player.ui.detail

/**
 * 0.2.1.4 番号去重：番号只在信息行显示一次，片名与简介若以“番号 + 分隔符”开头则去掉。
 * 识别规则沿用 0.2.1.2（^[A-Z0-9]{2,8}-\d{2,6}[A-Z]?）。
 */
object DetailCodeStripper {
    private val LEADING_CODE_REGEX = Regex(
        "^\\s*[\\[\\(（【]?([A-Z0-9]{2,8}-\\d{2,6}[A-Z]?)[\\]\\)）】]?\\s*[:：\\-·|/_]?\\s*",
        RegexOption.IGNORE_CASE,
    )

    fun stripLeadingCode(text: String, code: String? = null, keepOriginalIfBlank: Boolean = false): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val match = LEADING_CODE_REGEX.find(trimmed) ?: return trimmed
        val matchedCode = match.groupValues[1].uppercase()
        if (!code.isNullOrBlank() && !matchedCode.equals(code.trim(), ignoreCase = true)) {
            return trimmed
        }
        val stripped = trimmed.substring(match.range.last + 1).trim()
        return if (stripped.isEmpty() && keepOriginalIfBlank) trimmed else stripped
    }
}

/**
 * 0.2.1.4 详情页简介清洗：
 * 1) 若简介中含刮削拼进去的“发行日期：…片商：…导演：…评分：…类型：…”，从“发行日期：”起截掉；
 * 2) 若开头重复出现番号，去掉开头番号；截完为空则返回空串（整块不显示）。
 */
object DetailOverviewSanitizer {
    private val CUT_MARKERS = listOf("发行日期：", "发行日期:", "發行日期：", "發行日期:")

    fun clean(raw: String?, code: String? = null): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        var cutIdx = -1
        for (marker in CUT_MARKERS) {
            val idx = text.indexOf(marker)
            if (idx >= 0 && (cutIdx < 0 || idx < cutIdx)) {
                cutIdx = idx
            }
        }
        val kept = (if (cutIdx >= 0) text.substring(0, cutIdx) else text).trim()
        if (kept.isEmpty()) return ""
        return DetailCodeStripper.stripLeadingCode(kept, code = code, keepOriginalIfBlank = false)
    }
}

/**
 * 0.2.1.3 剧照切片与地址构造策略：
 * - index 0 已用作顶部大图；
 * - BackdropImageTags 超过 1 张时，取 index 1..min(7, lastIndex)（每部最多显示 7 张）；
 * - 不足 2 张时返回空列表（整块不显示）。
 */
data class StillImageEntry(
    val index: Int,
    val tag: String,
)

object DetailStillsPolicy {
    const val MAX_STILLS = 7

    fun extractStillEntries(backdropImageTags: List<String>): List<StillImageEntry> {
        if (backdropImageTags.size <= 1) return emptyList()
        val endIndex = minOf(MAX_STILLS, backdropImageTags.lastIndex)
        val result = ArrayList<StillImageEntry>(endIndex)
        for (i in 1..endIndex) {
            val tag = backdropImageTags[i].trim()
            if (tag.isNotEmpty()) {
                result.add(StillImageEntry(index = i, tag = tag))
            }
        }
        return result
    }

    fun buildStillThumbUrl(baseUrl: String, itemId: String, index: Int, tag: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/Items/$itemId/Images/Backdrop/$index?maxWidth=480&quality=80&tag=$tag"
    }

    fun buildStillFullUrl(baseUrl: String, itemId: String, index: Int, tag: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/Items/$itemId/Images/Backdrop/$index?maxWidth=1920&quality=90&tag=$tag"
    }
}

enum class DetailSection {
    HERO,
    HEADER,
    TAGS,
    ACTIONS,
    OVERVIEW,
    CAST,
    STILLS,
    SIMILAR,
    CREDITS,
    MEDIA_INFO,
}

/**
 * 0.2.1.4 详情页严格区块顺序策略（已移除艺术图块）：没有的块整块不显示。
 */
object DetailSectionOrderPolicy {
    fun visibleSections(
        hasTags: Boolean,
        canPlay: Boolean,
        hasOverviewOrSkeleton: Boolean,
        hasCast: Boolean,
        hasStills: Boolean,
        hasSimilar: Boolean,
        hasCredits: Boolean,
        hasMediaInfo: Boolean,
    ): List<DetailSection> = buildList {
        add(DetailSection.HERO)
        add(DetailSection.HEADER)
        if (hasTags) add(DetailSection.TAGS)
        if (canPlay) add(DetailSection.ACTIONS)
        if (hasOverviewOrSkeleton) add(DetailSection.OVERVIEW)
        if (hasCast) add(DetailSection.CAST)
        if (hasStills) add(DetailSection.STILLS)
        if (hasSimilar) add(DetailSection.SIMILAR)
        if (hasCredits) add(DetailSection.CREDITS)
        if (hasMediaInfo) add(DetailSection.MEDIA_INFO)
    }
}

/**
 * 0.2.1.4 详情页元信息单行格式化：
 * - 评分的 ★ 与分数用不换行空格（\u00A0）连接，永不拆行；
 * - 整行单行显示；窄屏超出时优先保留日期与评分，省略日期以外的项。
 */
data class DetailMetaParts(
    val code: String? = null,
    val date: String? = null,
    val duration: String? = null,
    val rating: String? = null,
)

object DetailMetaLineFormatter {
    const val NBSP = "\u00A0"

    fun formatRating(communityRating: Double?): String? {
        val r = communityRating?.takeIf { it > 0.0 } ?: return null
        return String.format(java.util.Locale.US, "★$NBSP%.1f", r)
    }

    fun normalizeRatingSpacing(raw: String): String =
        raw.replace("★ ", "★$NBSP")

    /**
     * 0.2.1.5 候选退化顺序：
     * - 有番号时永远保留番号，日期次之，先去时长再去评分：[番号,日期,时长,评分] → [番号,日期,评分] → [番号,日期] → [番号]；
     * - 无番号时：[日期,时长,评分] → [日期,评分] → [日期]。
     */
    fun candidates(parts: DetailMetaParts): List<String> {
        val c = parts.code?.trim()?.takeIf { it.isNotEmpty() }
        val d = parts.date?.trim()?.takeIf { it.isNotEmpty() }
        val dur = parts.duration?.trim()?.takeIf { it.isNotEmpty() }
        val r = parts.rating?.trim()?.takeIf { it.isNotEmpty() }?.let(::normalizeRatingSpacing)

        val rawLists = if (c != null) {
            listOf(
                listOfNotNull(c, d, dur, r),
                listOfNotNull(c, d, r),
                listOfNotNull(c, d),
                listOf(c),
            )
        } else {
            listOf(
                listOfNotNull(d, dur, r),
                listOfNotNull(d, r),
                listOfNotNull(d),
            )
        }
        return rawLists
            .filter { it.isNotEmpty() }
            .map { it.joinToString(" · ") }
            .distinct()
    }

    fun selectFittingLine(candidates: List<String>, fits: (String) -> Boolean): String {
        if (candidates.isEmpty()) return ""
        for (line in candidates) {
            if (fits(line)) return line
        }
        return candidates.last()
    }

    /**
     * 字符数兜底版本（保留给无 TextMeasurer 场景）。
     */
    fun buildSingleLine(parts: DetailMetaParts, maxChars: Int = 34): String {
        val list = candidates(parts)
        return selectFittingLine(list) { it.length <= maxChars }
    }
}

/**
 * 0.2.2 详情页首屏居中信息行：日期 · 类型(前2个，用 / 连接) · 时长。
 */
object DetailHeroInfoLineFormatter {
    fun format(
        date: String? = null,
        genres: List<String> = emptyList(),
        duration: String? = null,
    ): String {
        val datePart = date?.trim()?.takeIf { it.isNotEmpty() }
        val genrePart = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(2)
            .joinToString(" / ").takeIf { it.isNotEmpty() }
        val durationPart = duration?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(datePart, genrePart, durationPart).joinToString(" · ")
    }
}

/**
 * 0.2.2 详情页无框操作行策略：
 * - 流光影廊电影：一起看 | 收藏 | 已看 | 从头播放（4 项）；
 * - 非流光影廊电影：收藏 | 已看 | 从头播放（3 项）；
 * - 剧集且有下一集时追加「下一集」。
 */
enum class DetailActionId {
    WATCH_TOGETHER,
    FAVORITE,
    PLAYED,
    FROM_START,
    NEXT_EPISODE,
}

object DetailActionRowPolicy {
    fun resolveActions(
        showWatchTogether: Boolean,
        hasNextEpisode: Boolean = false,
    ): List<DetailActionId> = buildList {
        if (showWatchTogether) add(DetailActionId.WATCH_TOGETHER)
        add(DetailActionId.FAVORITE)
        add(DetailActionId.PLAYED)
        if (hasNextEpisode) add(DetailActionId.NEXT_EPISODE)
    }
}

/**
 * 0.2.2 演职人员排序策略：导演排在第一位（标注「导演」），随后为演员（标注「演员」）。
 */
data class DetailOrderedPerson(
    val id: String,
    val name: String,
    val roleLabel: String,
    val imageTag: String?,
    val isDirector: Boolean,
)

object DetailCastPolicy {
    fun buildOrderedCast(
        people: List<com.liuguang.player.data.EmbyPerson>,
        maxCount: Int = 18,
    ): List<DetailOrderedPerson> {
        val seen = HashSet<String>()
        val result = ArrayList<DetailOrderedPerson>()

        fun addByType(typeName: String, roleLabel: String, isDirector: Boolean) {
            for (p in people) {
                if (result.size >= maxCount) return
                val name = p.name.trim()
                if (name.isEmpty()) continue
                if (!p.type.equals(typeName, ignoreCase = true)) continue
                val key = p.id.trim().ifEmpty { name.lowercase() }
                if (!seen.add(key)) continue
                result.add(
                    DetailOrderedPerson(
                        id = p.id.trim(),
                        name = name,
                        roleLabel = roleLabel,
                        imageTag = p.primaryImageTag?.trim()?.takeIf { it.isNotEmpty() },
                        isDirector = isDirector,
                    ),
                )
            }
        }

        addByType("Director", "导演", isDirector = true)
        addByType("Actor", "演员", isDirector = false)
        return result
    }
}

/**
 * 0.2.2 影片资料两列网格表策略：
 * 2 列单元格（发行日期|时长、番号|评分、分辨率|编码、音频|字幕、文件|码率）+ 底部全宽行（类型/片商/导演/原名）。
 * 缺失字段自动省略，不留空行或占位符；原名与片名相同时省略。
 */
data class DetailInfoCell(
    val label: String,
    val value: String,
)

data class DetailInfoTableModel(
    val gridRows: List<Pair<DetailInfoCell, DetailInfoCell?>> = emptyList(),
    val genres: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val directors: List<DetailPersonLinkUi> = emptyList(),
    val originalTitle: String? = null,
) {
    val isEmpty: Boolean
        get() = gridRows.isEmpty() &&
            genres.isEmpty() &&
            studios.isEmpty() &&
            directors.isEmpty() &&
            originalTitle.isNullOrBlank()
}

object DetailInfoTablePolicy {
    fun build(
        releaseDate: String? = null,
        duration: String? = null,
        code: String? = null,
        rating: String? = null,
        resolution: String? = null,
        codec: String? = null,
        audio: String? = null,
        subtitle: String? = null,
        container: String? = null,
        bitrate: String? = null,
        genres: List<String> = emptyList(),
        studios: List<String> = emptyList(),
        directors: List<DetailPersonLinkUi> = emptyList(),
        originalTitle: String? = null,
        displayTitle: String = "",
        rawTitle: String = "",
    ): DetailInfoTableModel {
        val cells = buildList {
            fun addIfPresent(label: String, raw: String?) {
                val v = raw?.trim().orEmpty()
                if (v.isNotEmpty()) add(DetailInfoCell(label, v))
            }
            addIfPresent("发行日期", releaseDate)
            addIfPresent("时长", duration)
            addIfPresent("番号", code)
            addIfPresent("评分", rating)
            addIfPresent("分辨率", resolution)
            addIfPresent("编码", codec)
            addIfPresent("音频", audio)
            addIfPresent("字幕", subtitle)
            addIfPresent("文件", container)
            addIfPresent("码率", bitrate)
        }

        val rows = ArrayList<Pair<DetailInfoCell, DetailInfoCell?>>()
        var i = 0
        while (i < cells.size) {
            val left = cells[i]
            val right = if (i + 1 < cells.size) cells[i + 1] else null
            rows.add(left to right)
            i += 2
        }

        val cleanGenres = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleanStudios = studios.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleanDirectors = directors.filter { it.name.isNotBlank() }.distinctBy { it.id.ifBlank { it.name } }

        val cleanOriginal = originalTitle?.trim()?.takeIf { orig ->
            orig.isNotEmpty() &&
                !orig.equals(displayTitle.trim(), ignoreCase = true) &&
                !orig.equals(rawTitle.trim(), ignoreCase = true)
        }

        return DetailInfoTableModel(
            gridRows = rows,
            genres = cleanGenres,
            studios = cleanStudios,
            directors = cleanDirectors,
            originalTitle = cleanOriginal,
        )
    }

    fun extractResolution(videoDisplayTitle: String?, fallbackTitle: String = ""): String? {
        val text = videoDisplayTitle?.trim().orEmpty()
        val candidates = listOf(text, fallbackTitle)
        for (src in candidates) {
            if (src.isBlank()) continue
            when {
                src.contains("4K", ignoreCase = true) || src.contains("2160p", ignoreCase = true) -> return "4K"
                src.contains("1440p", ignoreCase = true) || src.contains("2K", ignoreCase = true) -> return "2K"
                src.contains("1080p", ignoreCase = true) || src.contains("1080i", ignoreCase = true) -> return "1080p"
                src.contains("720p", ignoreCase = true) -> return "720p"
                src.contains("480p", ignoreCase = true) -> return "480p"
            }
        }
        return null
    }
}

