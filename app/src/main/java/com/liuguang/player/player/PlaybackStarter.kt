package com.liuguang.player.player

import com.liuguang.player.data.ExternalSubtitleSpec
import com.liuguang.player.data.PlaybackInfoReason
import com.liuguang.player.data.PlaybackInfoResponse
import com.liuguang.player.data.PlaybackReportRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

interface PlaybackApiGateway {
    suspend fun getPlaybackInfo(userId: String, itemId: String): PlaybackInfoResponse
    suspend fun getPlaybackInfo(
        userId: String,
        itemId: String,
        reason: PlaybackInfoReason,
    ): PlaybackInfoResponse = getPlaybackInfo(userId, itemId)
    suspend fun getPlaybackInfo(
        userId: String,
        itemId: String,
        reason: PlaybackInfoReason,
        startTimeTicks: Long,
    ): PlaybackInfoResponse = getPlaybackInfo(userId, itemId, reason)
    suspend fun reportPlayingStart(report: PlaybackReportRequest)
}

data class PrefetchedPlaybackEntry(
    val itemId: String,
    val userId: String,
    val info: PlaybackInfoResponse,
    val fetchedAtMs: Long,
    val fetchedGeneration: Long = 0L,
    val localSubtitles: List<ExternalSubtitleSpec> = emptyList(),
)

object PlaybackPrefetchPolicy {
    const val PREFETCH_TTL_MS: Long = 90_000L

    fun isFresh(
        fetchedAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = PREFETCH_TTL_MS,
    ): Boolean {
        if (fetchedAtMs <= 0L) return false
        val age = nowMs - fetchedAtMs
        return age in 0L..ttlMs
    }

    /**
     * A prefetched PlaybackInfo may be reused ONLY if:
     * 1. It matches the same user and item,
     * 2. It is within the 90s freshness window, AND
     * 3. No playback of any item has started on this device since it was prefetched
     *    ([entry.fetchedGeneration] == [currentPlaybackGeneration]).
     */
    fun canReuse(
        entry: PrefetchedPlaybackEntry?,
        userId: String,
        itemId: String,
        currentPlaybackGeneration: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (entry == null) return false
        if (entry.userId != userId || entry.itemId != itemId) return false
        if (entry.fetchedGeneration != currentPlaybackGeneration) return false
        return isFresh(entry.fetchedAtMs, nowMs)
    }
}

object PlaybackReadaheadPolicy {
    const val NORMAL_READAHEAD_SECS = "5"
    const val RESUME_INITIAL_READAHEAD_SECS = "0"

    /**
     * When starting at a resume offset (startPositionSec > 0), disable initial readahead
     * so mpv does not download ~16MB from the start of the file before seeking.
     * Restored to [NORMAL_READAHEAD_SECS] right after the first playback-restart event.
     */
    fun initialReadaheadSecs(startPositionSec: Double): String =
        if (startPositionSec > 0.0) RESUME_INITIAL_READAHEAD_SECS else NORMAL_READAHEAD_SECS
}

object Http403RetryPolicy {
    /**
     * Allows exactly one automatic fresh-PlaybackInfo retry when stream fetch hits HTTP 403.
     */
    fun shouldRetryAfterEndFileError(
        lastUpstreamStatusCode: Int?,
        alreadyRetried: Boolean,
    ): Boolean = lastUpstreamStatusCode == 403 && !alreadyRetried
}

data class ResolvedPlayback(
    val info: PlaybackInfoResponse,
    val fromPrefetch: Boolean,
    val localSubtitles: List<ExternalSubtitleSpec>?,
)

class PlaybackStarter(
    private val gateway: PlaybackApiGateway,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    /**
     * Resolves PlaybackInfo using [prefetched] only if [PlaybackPrefetchPolicy.canReuse] holds
     * and [forceFresh] is false; otherwise fetches fresh PlaybackInfo from the server.
     */
    suspend fun resolvePlaybackInfo(
        userId: String,
        itemId: String,
        prefetched: PrefetchedPlaybackEntry?,
        currentPlaybackGeneration: Long = 0L,
        forceFresh: Boolean = false,
        reason: PlaybackInfoReason = PlaybackInfoReason.START_PLAYBACK,
        startTimeTicks: Long = 0L,
    ): ResolvedPlayback {
        val now = clockMs()
        if (
            !forceFresh &&
            PlaybackPrefetchPolicy.canReuse(
                entry = prefetched,
                userId = userId,
                itemId = itemId,
                currentPlaybackGeneration = currentPlaybackGeneration,
                nowMs = now,
            ) &&
            prefetched != null
        ) {
            return ResolvedPlayback(
                info = prefetched.info,
                fromPrefetch = true,
                localSubtitles = prefetched.localSubtitles,
            )
        }
        val fresh = gateway.getPlaybackInfo(userId, itemId, reason, startTimeTicks)
        return ResolvedPlayback(
            info = fresh,
            fromPrefetch = false,
            localSubtitles = null,
        )
    }

    /**
     * Fires /Sessions/Playing asynchronously in [reportScope] without blocking playback startup.
     * Any failure is caught and passed to [onError] (logging only).
     */
    fun reportStartNonBlocking(
        reportScope: CoroutineScope,
        report: PlaybackReportRequest,
        onError: (Throwable) -> Unit = {},
    ) {
        reportScope.launch {
            try {
                gateway.reportPlayingStart(report)
            } catch (t: Throwable) {
                onError(t)
            }
        }
    }
}
