package com.liuguang.player.data

data class TrackOption(
    val id: Int,
    val title: String,
    val language: String?,
    val isExternal: Boolean = false,
    val isSelected: Boolean = false,
    val codec: String? = null,
) {
    fun displayLabel(): String {
        val parts = mutableListOf<String>()
        if (title.isNotBlank()) parts += title
        if (!language.isNullOrBlank() && !title.contains(language, ignoreCase = true)) {
            parts += language.uppercase()
        }
        if (isExternal) {
            parts += "外挂"
        }
        return if (parts.isEmpty()) "轨道 #$id" else parts.joinToString(" · ")
    }
}

object SubtitleSelector {
    private val CHINESE_LANG_CODES = setOf(
        "chi",
        "zho",
        "chs",
        "cht",
        "zh",
        "zh-cn",
        "zh-tw",
        "zh-hk",
        "zh-sg",
        "zh-hans",
        "zh-hant",
        "cmn",
        "chinese",
    )

    fun isChineseSubtitle(track: TrackOption): Boolean {
        val lang = track.language?.trim()?.lowercase()?.replace('_', '-')
        if (!lang.isNullOrEmpty()) {
            if (lang in CHINESE_LANG_CODES) return true
            if (lang.startsWith("zh-") || lang.startsWith("chi-") || lang.startsWith("zho-")) return true
        }
        return track.title.contains("中")
    }

    fun selectDefaultChineseSubtitle(tracks: List<TrackOption>): TrackOption? =
        tracks.firstOrNull { isChineseSubtitle(it) }
}
