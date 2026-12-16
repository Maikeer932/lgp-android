package com.liuguang.player.player

import android.content.Context
import android.util.Log
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.ExternalSubtitleSpec
import com.liuguang.player.data.PlaybackInfoReason
import com.liuguang.player.data.TimeTicks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

class PlaybackPrewarmer(
    context: Context,
    private val apiClient: EmbyApiClient,
    private val localStreamProxy: LocalStreamProxy,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val subtitleCacheDir = File(appContext.cacheDir, "subtitles").apply { mkdirs() }
    private val lock = Any()
    private val prerollGuard = ResumePrerollGuard()
    private val playbackGeneration = AtomicLong(0L)

    @Volatile
    private var prefetchedEntry: PrefetchedPlaybackEntry? = null
    @Volatile
    private var inFlightPrefetchKey: String? = null
    @Volatile
    private var inFlightPrefetchDeferred: CompletableDeferred<PrefetchedPlaybackEntry?>? = null
    private var prefetchJob: Job? = null
    private var prerollJob: Job? = null

    fun currentPlaybackGeneration(): Long = playbackGeneration.get()

    /**
     * Must be called whenever real playback starts on this device (any item, any PlaySession).
     * Invalidates any previously prefetched PlaybackInfo so stale PlaySessions are never reused.
     */
    fun markPlaybackStarted(): Long {
        val nextGen = playbackGeneration.incrementAndGet()
        prefetchedEntry = null
        return nextGen
    }

    fun invalidatePrefetch() {
        prefetchedEntry = null
    }

    private var warmController: PlayerController? = null
    private var warmControllerMode: DecodeMode? = null
    private var warmForItemId: String? = null
    private var warmupJob: Job? = null

    /**
     * Prefetches PlaybackInfo (and downloads any external subtitles to local cache)
     * strictly for the single item currently opened on DetailScreen.
     * If [resumePositionTicks] > 30s and [localProxyEnabled] is true, runs a single bounded
     * resume preroll through [localStreamProxy] to populate the resume byte cache.
     */
    fun prefetchForDetail(
        userId: String,
        itemId: String,
        token: String,
        resumePositionTicks: Long = 0L,
        localProxyEnabled: Boolean = true,
    ) {
        // Gallery-only: NEVER prefetch PlaybackInfo or preroll on other servers
        if (!apiClient.isActiveServerGallery()) return
        val existing = prefetchedEntry
        val genNow = playbackGeneration.get()
        if (
            PlaybackPrefetchPolicy.canReuse(
                entry = existing,
                userId = userId,
                itemId = itemId,
                currentPlaybackGeneration = genNow,
            ) &&
            existing != null
        ) {
            maybeStartVideoPreroll(itemId, existing.info, token, resumePositionTicks, localProxyEnabled)
            return
        }
        val targetKey = "$userId::$itemId"
        if (inFlightPrefetchKey == targetKey && inFlightPrefetchDeferred?.isActive == true) {
            return
        }
        prefetchJob?.cancel()
        val deferred = CompletableDeferred<PrefetchedPlaybackEntry?>()
        inFlightPrefetchKey = targetKey
        inFlightPrefetchDeferred = deferred
        prefetchJob = scope.launch {
            try {
                val fetchGen = playbackGeneration.get()
                val info = apiClient.getPlaybackInfo(userId, itemId, PlaybackInfoReason.PREFETCH)
                val fetchedAt = System.currentTimeMillis()
                val source = info.mediaSources.firstOrNull()
                val remoteSubs = if (source != null) {
                    apiClient.buildExternalSubtitles(itemId, source, token)
                } else {
                    emptyList()
                }
                // Only store if no playback started while getPlaybackInfo was in-flight
                var stored: PrefetchedPlaybackEntry? = null
                if (playbackGeneration.get() == fetchGen) {
                    stored = PrefetchedPlaybackEntry(
                        itemId = itemId,
                        userId = userId,
                        info = info,
                        fetchedAtMs = fetchedAt,
                        fetchedGeneration = fetchGen,
                        localSubtitles = remoteSubs,
                    )
                    prefetchedEntry = stored
                }
                deferred.complete(stored)
                // 0.2.7 字幕下载与视频首段预热完全并行，不再互相阻塞
                if (remoteSubs.isNotEmpty()) {
                    scope.launch {
                        val downloaded = downloadSubtitlesToCache(itemId, remoteSubs)
                        val cur = prefetchedEntry
                        if (cur != null && cur.itemId == itemId && cur.fetchedAtMs == fetchedAt) {
                            prefetchedEntry = cur.copy(localSubtitles = downloaded)
                        }
                    }
                }
                if (playbackGeneration.get() == fetchGen) {
                    maybeStartVideoPreroll(itemId, info, token, resumePositionTicks, localProxyEnabled)
                }
            } catch (e: Exception) {
                deferred.complete(null)
                Log.d(TAG, "prefetch item_id=$itemId skipped: ${e.javaClass.simpleName}")
            } finally {
                if (inFlightPrefetchDeferred === deferred) {
                    inFlightPrefetchDeferred = null
                    inFlightPrefetchKey = null
                }
            }
        }
    }

    private fun maybeStartVideoPreroll(
        itemId: String,
        info: com.liuguang.player.data.PlaybackInfoResponse,
        token: String,
        resumePositionTicks: Long,
        localProxyEnabled: Boolean,
    ) {
        if (!localProxyEnabled) return
        val source = info.mediaSources.firstOrNull() ?: return
        val resumeSec = TimeTicks.ticksToSeconds(resumePositionTicks)
        if (resumeSec <= 30.0) {
            // 新片从头播：直接通过 LocalStreamProxy 预热前 2 MiB（支持与真实起播实时合并）
            val remoteUrl = apiClient.buildStreamUrl(itemId, source, info.playSessionId, token)
            localStreamProxy.prefetchHeadBytes(
                itemId = itemId,
                upstreamUrl = remoteUrl,
                mediaSourceId = source.id,
            )
            return
        }
        if (!prerollGuard.tryAcquire(itemId)) return

        prerollJob?.cancel()
        prerollJob = scope.launch(Dispatchers.Default) {
            try {
                // Wait briefly for warmController to finish init
                var ctrl: PlayerController? = null
                for (i in 0 until 25) {
                    if (!isActive) return@launch
                    ctrl = synchronized(lock) {
                        if (warmForItemId == itemId) warmController else null
                    }
                    if (ctrl != null) break
                    delay(100L)
                }
                if (ctrl == null || !isActive) return@launch

                val remoteUrl = apiClient.buildStreamUrl(itemId, source, info.playSessionId, token)
                val proxyUrl = localStreamProxy.registerStream(
                    itemId = itemId,
                    upstreamUrl = remoteUrl,
                    mediaSourceId = source.id,
                    isPreroll = true,
                )
                val targetStartSec = max(0.0, resumeSec - 3.0)
                val bytesBefore = localStreamProxy.bytesForwardedForItem(itemId)

                ctrl.startPrerollPaused(proxyUrl, targetStartSec)

                // Wait for file-loaded then ~4MB forwarded (bounded to 8s max)
                var loaded = false
                var bytesAtLoaded = bytesBefore
                val deadlineMs = System.currentTimeMillis() + 8_000L
                while (isActive && System.currentTimeMillis() < deadlineMs) {
                    if (!loaded && ctrl.isPrerollFileLoaded()) {
                        loaded = true
                        bytesAtLoaded = localStreamProxy.bytesForwardedForItem(itemId)
                    }
                    if (loaded) {
                        val delta = localStreamProxy.bytesForwardedForItem(itemId) - bytesAtLoaded
                        if (delta >= PREROLL_TARGET_BYTES) break
                    }
                    delay(150L)
                }
                ctrl.stopPlayback()
            } catch (e: Exception) {
                Log.d(TAG, "preroll item_id=$itemId ended: ${e.javaClass.simpleName}")
            } finally {
                prerollGuard.release(itemId)
            }
        }
    }

    fun cancelPreroll(itemId: String) {
        prerollJob?.cancel()
        prerollJob = null
        val ctrl = synchronized(lock) {
            if (warmForItemId == itemId) warmController else null
        }
        ctrl?.stopPlayback()
        prerollGuard.release(itemId)
    }

    fun getPrefetched(userId: String, itemId: String): PrefetchedPlaybackEntry? {
        val entry = prefetchedEntry ?: return null
        return if (entry.userId == userId && entry.itemId == itemId) entry else null
    }

    /**
     * Returns an already-cached prefetched PlaybackInfo, or waits briefly if a prefetch
     * for the exact same (userId, itemId) is currently in flight — preventing duplicate
     * PlaybackInfo requests when the user taps Play immediately after entering DetailScreen.
     */
    suspend fun getOrAwaitPrefetched(
        userId: String,
        itemId: String,
        timeoutMs: Long = 3_000L,
    ): PrefetchedPlaybackEntry? {
        getPrefetched(userId, itemId)?.let { return it }
        val key = "$userId::$itemId"
        val deferred = inFlightPrefetchDeferred
        if (inFlightPrefetchKey == key && deferred != null) {
            return withTimeoutOrNull(timeoutMs) { deferred.await() }
        }
        return null
    }

    suspend fun downloadSubtitlesToCache(
        itemId: String,
        specs: List<ExternalSubtitleSpec>,
    ): List<ExternalSubtitleSpec> = withContext(Dispatchers.IO) {
        if (specs.isEmpty()) return@withContext emptyList()
        coroutineScope {
            specs.mapIndexed { idx, spec ->
                async {
                    val localPath = downloadSingleSubtitle(itemId, idx, spec.url)
                    if (localPath != null) spec.copy(url = localPath) else spec
                }
            }.awaitAll()
        }
    }

    private fun downloadSingleSubtitle(itemId: String, index: Int, url: String): String? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return url
        return try {
            val ext = url.substringBefore("?").substringAfterLast('.', "srt")
                .takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) } ?: "srt"
            val outFile = File(subtitleCacheDir, "sub_${itemId}_${index}.$ext")
            val req = Request.Builder().url(url).get().build()
            apiClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.isEmpty()) return null
                outFile.writeBytes(bytes)
                outFile.absolutePath
            }
        } catch (e: Exception) {
            Log.d(TAG, "sub download item_id=$itemId idx=$index failed: ${e.javaClass.simpleName}")
            null
        }
    }

    fun warmUpController(itemId: String, mode: DecodeMode) {
        synchronized(lock) {
            if (warmController != null && warmControllerMode == mode) {
                warmForItemId = itemId
                return
            }
            warmController?.release()
            warmController = null
            warmControllerMode = null
            warmForItemId = itemId
        }
        warmupJob?.cancel()
        warmupJob = scope.launch(Dispatchers.Default) {
            val created = PlayerController(appContext, initialDecodeMode = mode)
            var shouldRelease = false
            synchronized(lock) {
                if (warmForItemId == itemId && warmController == null) {
                    warmController = created
                    warmControllerMode = mode
                } else {
                    shouldRelease = true
                }
            }
            if (shouldRelease) {
                created.release()
            }
        }
    }

    fun takeWarmController(itemId: String, mode: DecodeMode): PlayerController? {
        cancelPreroll(itemId)
        synchronized(lock) {
            val existing = warmController
            if (existing != null && warmControllerMode == mode) {
                warmController = null
                warmControllerMode = null
                warmForItemId = null
                return existing
            }
            return null
        }
    }

    fun releaseUnusedWarmController(itemId: String) {
        cancelPreroll(itemId)
        val toRelease: PlayerController?
        synchronized(lock) {
            if (warmForItemId != itemId) return
            warmForItemId = null
            toRelease = warmController
            warmController = null
            warmControllerMode = null
        }
        warmupJob?.cancel()
        toRelease?.release()
    }

    fun clearAll() {
        prefetchJob?.cancel()
        prerollJob?.cancel()
        warmupJob?.cancel()
        prefetchedEntry = null
        val toRelease: PlayerController?
        synchronized(lock) {
            warmForItemId = null
            toRelease = warmController
            warmController = null
            warmControllerMode = null
        }
        toRelease?.release()
    }

    companion object {
        private const val TAG = "PlaybackPrewarmer"
        private const val PREROLL_TARGET_BYTES = 4L * 1024L * 1024L
    }
}
