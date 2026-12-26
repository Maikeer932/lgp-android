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
import okhttp3.Request
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

internal data class PlaybackPrefetchKey(
    val server: String,
    val baseUrl: String,
    val userId: String,
    val itemId: String,
    private val token: String,
    val generation: Long,
) {
    override fun toString() = "PlaybackPrefetchKey(itemId=$itemId, generation=$generation)"
}

// One immutable identity owns both the active request and its completed result.
internal class PlaybackPrefetchSlot(val key: PlaybackPrefetchKey) {
    private val result = CompletableDeferred<PrefetchedPlaybackEntry?>()
    @Volatile var entry: PrefetchedPlaybackEntry? = null
        private set
    var job: Job? = null
    val pending get() = result.isActive

    fun publish(value: PrefetchedPlaybackEntry) {
        entry = value
        result.complete(value)
    }

    fun discard() {
        result.complete(null)
        job?.cancel()
    }

    suspend fun awaitFor(request: PlaybackPrefetchKey): PrefetchedPlaybackEntry? {
        if (key != request) return null
        val value = entry ?: result.await()
        return value?.takeIf {
            PlaybackPrefetchPolicy.canReuse(it, request.userId, request.itemId, request.generation)
        }
    }
}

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

    private var slot: PlaybackPrefetchSlot? = null
    private var prerollController: PlayerController? = null
    private var prerollJob: Job? = null

    fun currentPlaybackGeneration(): Long = playbackGeneration.get()

    /**
     * Must be called whenever real playback starts on this device (any item, any PlaySession).
     * Invalidates any previously prefetched PlaybackInfo so stale PlaySessions are never reused.
     */
    fun markPlaybackStarted(): Long = synchronized(lock) {
        invalidatePrefetch()
        playbackGeneration.incrementAndGet()
    }

    fun invalidatePrefetch() = synchronized(lock) {
        slot?.discard()
        slot = null
    }

    private fun key(userId: String, itemId: String, token: String) = PlaybackPrefetchKey(
        apiClient.activeServerId(), apiClient.activeBaseUrl(), userId, itemId, token, playbackGeneration.get(),
    )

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
        synchronized(lock) {
            val identity = key(userId, itemId, token)
            val previous = slot
            if (previous != null && previous.key == identity) {
                val existing = previous.entry
                if (previous.pending) return
                if (existing != null && PlaybackPrefetchPolicy.canReuse(existing, userId, itemId, identity.generation)) {
                    maybeStartVideoPreroll(itemId, existing.info, token, resumePositionTicks, localProxyEnabled)
                    return
                }
            }
            previous?.discard()
            val request = PlaybackPrefetchSlot(identity)
            slot = request
            request.job = scope.launch {
                try {
                    val info = apiClient.getPlaybackInfo(
                        userId = userId,
                        itemId = itemId,
                        reason = PlaybackInfoReason.PREFETCH,
                        startTimeTicks = resumePositionTicks,
                    )
                    val fetchedAt = System.currentTimeMillis()
                    val source = info.mediaSources.firstOrNull()
                    val remoteSubs = if (source != null) {
                        apiClient.buildExternalSubtitles(itemId, source, token)
                    } else {
                        emptyList()
                    }
                    val stored = PrefetchedPlaybackEntry(
                        itemId = itemId,
                        userId = userId,
                        info = info,
                        fetchedAtMs = fetchedAt,
                        fetchedGeneration = identity.generation,
                        localSubtitles = remoteSubs,
                    )
                    synchronized(lock) {
                        if (!isActive || slot !== request || identity != key(userId, itemId, token)) return@launch
                        request.publish(stored)
                        if (warmForItemId == itemId) {
                            maybeStartVideoPreroll(itemId, info, token, resumePositionTicks, localProxyEnabled)
                        }
                    }
                    if (remoteSubs.isNotEmpty()) {
                        val downloaded = downloadSubtitlesToCache(itemId, remoteSubs)
                        synchronized(lock) {
                            if (slot === request) request.publish(stored.copy(localSubtitles = downloaded))
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "prefetch item_id=$itemId skipped: ${e.javaClass.simpleName}")
                } finally {
                    synchronized(lock) {
                        if (slot === request && request.pending) invalidatePrefetch()
                    }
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
        // 0.5.22: 无论从头播还是续播，统一用 LocalStreamProxy 预热文件头前 2 MiB（0ms 本地命中、与真实起播合并）；
        // 续播偏移点 16 MiB 块由服务端 playback-signer 依据 StartTimeTicks 并行预热进 rclone VFS 缓存。
        val remoteUrl = apiClient.buildStreamUrl(itemId, source, info.playSessionId, token)
        localStreamProxy.prefetchHeadBytes(
            itemId = itemId,
            upstreamUrl = remoteUrl,
            mediaSourceId = source.id,
        )
        val resumeSec = TimeTicks.ticksToSeconds(resumePositionTicks)
        if (resumeSec <= 30.0) {
            return
        }
        return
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
                val bytesBefore = synchronized(lock) {
                    if (!isActive || warmController !== ctrl || warmForItemId != itemId) return@launch
                    val proxyUrl = localStreamProxy.registerStream(
                        itemId = itemId,
                        upstreamUrl = remoteUrl,
                        mediaSourceId = source.id,
                        isPreroll = true,
                    )
                    val before = localStreamProxy.bytesForwardedForItem(itemId)
                    ctrl.startPrerollPaused(proxyUrl, max(0.0, resumeSec - 3.0))
                    prerollController = ctrl
                    before
                }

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
            } catch (e: Exception) {
                Log.d(TAG, "preroll item_id=$itemId ended: ${e.javaClass.simpleName}")
            } finally {
                synchronized(lock) {
                    if (prerollJob === coroutineContext[Job]) cancelPrerollLocked()
                }
            }
        }
    }

    private fun cancelPrerollLocked() {
        prerollJob?.cancel()
        prerollJob = null
        prerollController?.stopPlayback()
        prerollController = null
        prerollGuard.currentActiveItemId()?.let(prerollGuard::release)
    }

    // Share the original HTTP request and its network timeouts. A cancelled waiter
    // must not cancel the underlying request or cause a second fetch while it runs.
    suspend fun getOrAwaitPrefetched(
        userId: String,
        itemId: String,
        token: String,
    ): PrefetchedPlaybackEntry? {
        val request = synchronized(lock) { slot } ?: return null
        val result = request.awaitFor(key(userId, itemId, token)) ?: return null
        return synchronized(lock) {
            result.takeIf { request === slot && request.key == key(userId, itemId, token) }
        }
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
            if (warmForItemId == itemId && warmControllerMode == mode && warmupJob?.isActive == true) return
            if (warmForItemId != itemId || warmControllerMode != mode) cancelPrerollLocked()
            if (warmController != null && warmControllerMode == mode) {
                warmForItemId = itemId
                return
            }
            warmController?.release()
            warmController = null
            warmControllerMode = mode
            warmForItemId = itemId
            warmupJob?.cancel()
            warmupJob = scope.launch(Dispatchers.Default) {
                val created = PlayerController(appContext, initialDecodeMode = mode)
                val keep = synchronized(lock) {
                    if (isActive && warmForItemId == itemId && warmController == null) {
                        warmController = created
                        true
                    } else false
                }
                if (!keep) created.release()
            }
        }
    }

    fun takeWarmController(itemId: String, mode: DecodeMode): PlayerController? {
        synchronized(lock) {
            cancelPrerollLocked()
            warmupJob?.cancel()
            val existing = warmController
            val compatible = warmControllerMode == mode
            warmController = null
            warmControllerMode = null
            warmForItemId = null
            if (!compatible) {
                existing?.release()
                return null
            }
            return existing
        }
    }

    fun releaseUnusedWarmController(itemId: String) {
        val toRelease: PlayerController?
        synchronized(lock) {
            if (slot?.key?.itemId == itemId) invalidatePrefetch()
            if (warmForItemId != itemId) return
            cancelPrerollLocked()
            warmupJob?.cancel()
            warmForItemId = null
            toRelease = warmController
            warmController = null
            warmControllerMode = null
        }
        toRelease?.release()
    }

    fun clearAll() {
        val toRelease: PlayerController?
        synchronized(lock) {
            invalidatePrefetch()
            cancelPrerollLocked()
            warmupJob?.cancel()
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
