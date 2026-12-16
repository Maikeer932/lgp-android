package com.liuguang.player.player

enum class FallbackReason(val label: String) {
    VO_INIT_FAILED("vo 初始化失败"),
    NO_HWDEC_AFTER_FIRST_FRAME("首帧后未启用硬解"),
}

data class FallbackDecision(
    val shouldFallback: Boolean,
    val shouldPersist: Boolean,
    val reason: FallbackReason?,
    val nextLastFailedItemId: String?,
)

object DecodeFallbackPolicy {
    /**
     * Evaluates mpv log lines to detect genuine VO / mediacodec_embed initialization errors.
     * In libmpv, MPV_LOG_LEVEL_FATAL = 10 and MPV_LOG_LEVEL_ERROR = 20 (warn = 30).
     */
    fun isVoInitErrorLog(
        prefix: String,
        level: Int,
        text: String,
        errorLevelThreshold: Int = 20,
    ): Boolean {
        if (level <= 0 || level > errorLevelThreshold) return false
        val p = prefix.trim().lowercase()
        val t = text.trim().lowercase()
        if (p == "vo" || p.startsWith("vo/") || p.contains("mediacodec_embed")) {
            return true
        }
        return t.contains("mediacodec_embed") ||
            t.contains("error opening/initializing the selected video_out") ||
            t.contains("vo initialization failed")
    }

    /**
     * Checks whether HW_EMBED should fall back AFTER the first frame has rendered.
     * Never triggers before the first frame (no 3-second timer), and never overrides manual choice.
     * Only falls back if hwdec-current is "no" or blank; persists only after 2 consecutive
     * distinct items fail.
     */
    fun evaluateAfterFirstFrame(
        currentMode: DecodeMode,
        userManuallySelected: Boolean,
        firstFrameRendered: Boolean,
        hwdecCurrent: String?,
        itemId: String,
        lastFailedItemId: String?,
    ): FallbackDecision {
        if (userManuallySelected || currentMode != DecodeMode.HW_EMBED || !firstFrameRendered) {
            return FallbackDecision(
                shouldFallback = false,
                shouldPersist = false,
                reason = null,
                nextLastFailedItemId = lastFailedItemId,
            )
        }
        val normalized = hwdecCurrent?.trim()?.lowercase().orEmpty()
        val failed = normalized.isEmpty() || normalized == "no"
        if (!failed) {
            // Genuine hardware decode succeeded: reset consecutive failure memory
            return FallbackDecision(
                shouldFallback = false,
                shouldPersist = false,
                reason = null,
                nextLastFailedItemId = null,
            )
        }
        return recordFailure(
            itemId = itemId,
            lastFailedItemId = lastFailedItemId,
            reason = FallbackReason.NO_HWDEC_AFTER_FIRST_FRAME,
        )
    }

    /**
     * Checks whether HW_EMBED should fall back on a genuine VO initialization failure
     * (either MPV_ERROR_VO_INIT_FAILED or a vo/mediacodec_embed error log).
     * Persists only after 2 consecutive distinct items fail.
     */
    fun evaluateOnVoError(
        currentMode: DecodeMode,
        userManuallySelected: Boolean,
        itemId: String,
        lastFailedItemId: String?,
    ): FallbackDecision {
        if (userManuallySelected || currentMode != DecodeMode.HW_EMBED) {
            return FallbackDecision(
                shouldFallback = false,
                shouldPersist = false,
                reason = null,
                nextLastFailedItemId = lastFailedItemId,
            )
        }
        return recordFailure(
            itemId = itemId,
            lastFailedItemId = lastFailedItemId,
            reason = FallbackReason.VO_INIT_FAILED,
        )
    }

    /**
     * Complex subtitle codecs (bitmap PGS/DVD/DVB and styled ASS/SSA) cannot be rendered
     * faithfully by mediacodec_embed's basic overlay; they require GPU/libass (HW_COPY).
     */
    private val COMPLEX_SUBTITLE_CODECS = setOf(
        "ass",
        "ssa",
        "hdmv_pgs_subtitle",
        "pgs",
        "pgssub",
        "dvd_subtitle",
        "dvdsub",
        "dvb_subtitle",
        "dvbsub",
    )

    fun isComplexSubtitleCodec(codec: String?): Boolean {
        val norm = codec?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty()) return false
        return norm in COMPLEX_SUBTITLE_CODECS ||
            norm.contains("pgs") ||
            norm.contains("ass") ||
            norm.contains("ssa") ||
            norm.contains("dvd_sub") ||
            norm.contains("dvb_sub")
    }

    /**
     * Returns true when HW_EMBED should automatically switch to HW_COPY for the current
     * playback session (non-persistent) to render PGS/ASS subtitles properly.
     */
    fun shouldSwitchToGpuForSubtitle(
        currentMode: DecodeMode,
        userManuallySelected: Boolean,
        selectedSubtitleCodec: String?,
    ): Boolean {
        if (userManuallySelected || currentMode != DecodeMode.HW_EMBED) return false
        return isComplexSubtitleCodec(selectedSubtitleCodec)
    }

    private fun recordFailure(
        itemId: String,
        lastFailedItemId: String?,
        reason: FallbackReason,
    ): FallbackDecision {
        val isSecondDistinctItem = !lastFailedItemId.isNullOrBlank() &&
            itemId.isNotBlank() &&
            lastFailedItemId != itemId
        return FallbackDecision(
            shouldFallback = true,
            shouldPersist = isSecondDistinctItem,
            reason = reason,
            nextLastFailedItemId = itemId.ifBlank { lastFailedItemId },
        )
    }
}
