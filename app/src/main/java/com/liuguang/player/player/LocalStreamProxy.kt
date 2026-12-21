package com.liuguang.player.player

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.SocketFactory
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

data class ProxyConnectionStats(
    val requestCount: Int = 0,
    val ttfbMsList: List<Long> = emptyList(),
    val writeQueueBytes: Long = 0L,
    val shortTermHitBytes: Long = 0L,
    val resumeCacheHitBytes: Long = 0L,
    val networkBytes: Long = 0L,
) {
    val localHitBytes: Long
        get() = shortTermHitBytes + resumeCacheHitBytes

    fun formatSummary(): String {
        val queueMb = String.format(Locale.US, "%.1f", writeQueueBytes / (1024.0 * 1024.0))
        if (requestCount == 0) return "中转 0 次 / 写盘排队 ${queueMb}MB"
        val times = ttfbMsList.joinToString("/") { it.toString() }
        return "中转 $requestCount 次: 首字节 ${times}ms / 写盘排队 ${queueMb}MB"
    }

    fun formatLocalHitSummary(): String {
        val stMb = String.format(Locale.US, "%.1f", shortTermHitBytes / (1024.0 * 1024.0))
        val rsMb = String.format(Locale.US, "%.1f", resumeCacheHitBytes / (1024.0 * 1024.0))
        val netMb = String.format(Locale.US, "%.1f", networkBytes / (1024.0 * 1024.0))
        return "短期 ${stMb}MB / 续播 ${rsMb}MB / 网络 ${netMb}MB"
    }
}

private data class StreamRoute(
    val upstreamUrl: String,
    val mediaSourceId: String,
    val isPreroll: Boolean = false,
    val urlRefresher: (() -> String?)? = null,
    val headerTimeoutMs: Long = LocalStreamProxy.DEFAULT_UPSTREAM_HEADER_TIMEOUT_MS,
)

private data class CachedDirectUrl(
    val resolvedUrl: String,
    val originalUrl: String,
    val cachedAtMs: Long,
)

private data class KnownStreamMeta(
    val totalLength: Long,
    val contentType: String?,
    val updatedAtMs: Long,
)

private data class CacheWriteTask(
    val itemId: String,
    val mediaSourceId: String,
    val offset: Long,
    val data: ByteArray,
    val len: Int,
    val etag: String?,
    val lastMod: String?,
    val totalLength: Long,
    val contentType: String?,
)

/**
 * Represents an in-flight upstream download (typically started by detail-page preroll)
 * that can be joined live by real playback without cancelling and restarting the HTTP request.
 */
private class InFlightTransfer(
    val itemId: String,
    val mediaSourceId: String,
    val startOffset: Long,
    val upstreamUrl: String,
    val stagingFile: File,
    val call: Call,
) {
    val monitor = Object()

    @Volatile
    var headersReady: Boolean = false

    @Volatile
    var statusCode: Int = 0

    @Volatile
    var totalLength: Long = -1L

    @Volatile
    var contentType: String? = null

    @Volatile
    var etag: String? = null

    @Volatile
    var lastModified: String? = null

    @Volatile
    var writtenBytes: Long = 0L

    @Volatile
    var completed: Boolean = false

    @Volatile
    var failed: Boolean = false

    private var activeConsumers: Int = 1 // starts with the initiating caller

    fun reusableFor(item: String, source: String, url: String): Boolean =
        itemId == item && mediaSourceId == source && upstreamUrl == url &&
            !failed && !completed && !call.isCanceled()

    fun attachConsumer(): Boolean {
        synchronized(monitor) {
            if (failed || (completed && writtenBytes <= 0L)) return false
            activeConsumers++
            return true
        }
    }

    fun detachConsumer(): Int {
        synchronized(monitor) {
            activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
            return activeConsumers
        }
    }

    fun consumerCount(): Int = synchronized(monitor) { activeConsumers }

    fun markHeadersReady(
        code: Int,
        totalLen: Long,
        ct: String?,
        et: String?,
        lm: String?,
    ) {
        synchronized(monitor) {
            statusCode = code
            totalLength = totalLen
            contentType = ct
            etag = et
            lastModified = lm
            headersReady = true
            monitor.notifyAll()
        }
    }

    fun advanceWritten(newWritten: Long) {
        synchronized(monitor) {
            writtenBytes = newWritten
            monitor.notifyAll()
        }
    }

    fun markDone(isError: Boolean) {
        synchronized(monitor) {
            if (isError) failed = true
            completed = true
            headersReady = true
            monitor.notifyAll()
        }
    }

    fun awaitHeaders(timeoutMs: Long = 15_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        synchronized(monitor) {
            while (!headersReady) {
                val rem = deadline - System.currentTimeMillis()
                if (rem <= 0L) return false
                try {
                    monitor.wait(rem)
                } catch (_: InterruptedException) {
                    return false
                }
            }
            return statusCode == 200 || statusCode == 206
        }
    }
}

/**
 * Localhost-only HTTP stream relay bound strictly to 127.0.0.1 with an ephemeral port and
 * per-session random path token. Reuses [baseClient]'s OkHttp connection pool (HTTP/2),
 * shares bytes between preroll and real playback via [shortTermRangeCache] + live in-flight
 * coalescing, and populates [resumeByteCache] via a bounded asynchronous writer queue.
 */
class LocalStreamProxy(
    baseClient: OkHttpClient,
    private val maxConcurrentRequests: Int = 8,
    private val resumeByteCache: ResumeByteCache? = null,
    private val shortTermRangeCache: ShortTermRangeCache? = null,
    private val maxWriteQueueBytes: Long = DEFAULT_MAX_WRITE_QUEUE_BYTES,
    private val cacheWriteDelayMsForTest: Long = 0L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val streamClient: OkHttpClient = baseClient.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .socketFactory(HighThroughputSocketFactory())
        .dispatcher(
            okhttp3.Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 12
            },
        )
        .connectTimeout(THIRD_PARTY_HEADER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val lock = Any()
    private val streamRoutes = ConcurrentHashMap<String, StreamRoute>()
    private val resolvedDirectUrls = ConcurrentHashMap<String, CachedDirectUrl>()
    private val knownStreamMeta = ConcurrentHashMap<String, KnownStreamMeta>()
    private val routeSeq = AtomicLong(0)
    private val activeCalls = ConcurrentHashMap<Call, String>()
    private val inFlightTransfers = CopyOnWriteArrayList<InFlightTransfer>()
    private val lastUpstreamStatusByItem = ConcurrentHashMap<String, Int>()
    private val headerTimeoutScheduler: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "LocalStreamProxy-HeaderGuard").apply { isDaemon = true }
        }
    private val partialUpstreamExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "LocalStreamProxy-PartialUpstream").apply { isDaemon = true }
    }

    private val statsLock = Any()
    private var statsItemId: String = ""
    private val startupTtfbList = CopyOnWriteArrayList<Long>()
    private val startupRequestCount = AtomicInteger(0)
    private val startupShortTermHitBytes = AtomicLong(0)
    private val startupResumeCacheHitBytes = AtomicLong(0)
    private val startupNetworkBytes = AtomicLong(0)
    private val upstreamBytesTransferred = AtomicLong(0)
    private val itemBytesForwarded = ConcurrentHashMap<String, AtomicLong>()

    // Bounded async write queue for long-term ResumeByteCache (never blocks forwarding)
    private val writeQueue = LinkedBlockingQueue<CacheWriteTask>()
    private val queuedWriteBytes = AtomicLong(0)
    private val droppedWriteChunks = AtomicLong(0)
    private val droppedWriteBytes = AtomicLong(0)

    @Volatile
    private var cacheWriterThread: Thread? = null

    val totalUpstreamBytesRead: Long
        get() = upstreamBytesTransferred.get()

    val queuedWriteBytesCount: Long
        get() = queuedWriteBytes.get()

    val droppedWriteChunksCount: Long
        get() = droppedWriteChunks.get()

    val droppedWriteBytesCount: Long
        get() = droppedWriteBytes.get()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var executor: ThreadPoolExecutor? = null

    @Volatile
    var token: String = generateToken()
        private set

    val port: Int
        get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    fun ensureStarted(): Int {
        synchronized(lock) {
            val existing = serverSocket
            if (existing != null && !existing.isClosed) {
                return existing.localPort
            }
            token = generateToken()
            val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            val pool = ThreadPoolExecutor(
                2,
                (maxConcurrentRequests * 2).coerceAtLeast(6),
                60L,
                TimeUnit.SECONDS,
                SynchronousQueue(),
            )
            serverSocket = socket
            executor = pool

            if (resumeByteCache != null) {
                startCacheWriterLocked()
            }

            val thread = Thread({ acceptLoop(socket, pool) }, "LocalStreamProxy-Accept").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread
            return socket.localPort
        }
    }

    private fun startCacheWriterLocked() {
        val existing = cacheWriterThread
        if (existing != null && existing.isAlive) return
        val writer = Thread({ cacheWriterLoop() }, "LocalStreamProxy-CacheWriter").apply {
            isDaemon = true
            start()
        }
        cacheWriterThread = writer
    }

    private fun cacheWriterLoop() {
        val cache = resumeByteCache ?: return
        while (!Thread.currentThread().isInterrupted) {
            val task = try {
                writeQueue.take()
            } catch (_: InterruptedException) {
                break
            }
            try {
                if (cacheWriteDelayMsForTest > 0L) {
                    Thread.sleep(cacheWriteDelayMsForTest)
                }
                cache.recordBytes(
                    itemId = task.itemId,
                    mediaSourceId = task.mediaSourceId,
                    offset = task.offset,
                    data = task.data,
                    len = task.len,
                    etag = task.etag,
                    lastModified = task.lastMod,
                    totalLength = task.totalLength,
                    contentType = task.contentType,
                )
            } catch (_: InterruptedException) {
                break
            } catch (_: Exception) {
            } finally {
                queuedWriteBytes.addAndGet(-task.len.toLong()).let { v ->
                    if (v < 0L) queuedWriteBytes.set(0L)
                }
            }
        }
    }

    internal fun enqueueCacheWrite(
        itemId: String,
        mediaSourceId: String,
        offset: Long,
        data: ByteArray,
        len: Int,
        etag: String?,
        lastMod: String?,
        totalLength: Long,
        contentType: String?,
    ): Boolean {
        if (resumeByteCache == null || mediaSourceId.isBlank() || totalLength <= 0L || len <= 0) {
            return false
        }
        val size = len.toLong()
        while (true) {
            val cur = queuedWriteBytes.get()
            if (cur + size > maxWriteQueueBytes) {
                droppedWriteChunks.incrementAndGet()
                droppedWriteBytes.addAndGet(size)
                return false
            }
            if (queuedWriteBytes.compareAndSet(cur, cur + size)) {
                break
            }
        }
        val copy = data.copyOf(len)
        val offered = writeQueue.offer(
            CacheWriteTask(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                offset = offset,
                data = copy,
                len = len,
                etag = etag,
                lastMod = lastMod,
                totalLength = totalLength,
                contentType = contentType,
            )
        )
        if (!offered) {
            queuedWriteBytes.addAndGet(-size)
            droppedWriteChunks.incrementAndGet()
            droppedWriteBytes.addAndGet(size)
        }
        return offered
    }

    /**
     * 0.2.7 新片从头起播轻量首段预热：异步拉取前 [maxBytes]（默认 2 MiB）写入 [shortTermRangeCache]。
     * 复用 [startCoalescedInFlight]，若用户在预热未完成时点击播放，mpv 的 `bytes=0-` 请求会直接
     * 通过 [findAndAttachInFlight] 零等待搭便车，避免重复建连与二次 TTFB。
     */
    fun prefetchHeadBytes(
        itemId: String,
        upstreamUrl: String,
        mediaSourceId: String = "",
        maxBytes: Long = HEAD_PREFETCH_BYTES,
    ): Boolean {
        val stCache = shortTermRangeCache ?: return false
        if (mediaSourceId.isBlank() || maxBytes <= 0L) return false
        val start = when (val plan = stCache.planRead(itemId, mediaSourceId, 0L, maxBytes - 1L)) {
            is ShortTermReadPlan.FullHit -> return false
            is ShortTermReadPlan.PartialHit -> plan.upstreamStart
            ShortTermReadPlan.Miss -> 0L
        }
        if (inFlightTransfers.any {
                it.reusableFor(itemId, mediaSourceId, upstreamUrl) && it.startOffset == start
            }
        ) {
            return false
        }
        val route = StreamRoute(
            upstreamUrl = upstreamUrl,
            mediaSourceId = mediaSourceId,
            isPreroll = true,
        )
        val transfer = startCoalescedInFlight(
            route = route,
            itemId = itemId,
            reqStart = start,
            reqEnd = maxBytes - 1L,
            shortTermCache = stCache,
        ) ?: return false
        Thread({
            try {
                val deadline = System.currentTimeMillis() + 10_000L
                synchronized(transfer.monitor) {
                    while (!transfer.completed) {
                        val rem = deadline - System.currentTimeMillis()
                        if (rem <= 0L) break
                        try {
                            transfer.monitor.wait(rem)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }
            } finally {
                if (transfer.detachConsumer() <= 0 && !transfer.completed) {
                    try {
                        transfer.call.cancel()
                    } catch (_: Exception) {
                    }
                }
            }
        }, "LocalStreamProxy-HeadPrefetch-$itemId").apply {
            isDaemon = true
            start()
        }
        return true
    }

    fun registerStream(
        itemId: String,
        upstreamUrl: String,
        mediaSourceId: String = "",
        isPreroll: Boolean = false,
        urlRefresher: (() -> String?)? = null,
        headerTimeoutMs: Long = DEFAULT_UPSTREAM_HEADER_TIMEOUT_MS,
    ): String {
        val boundPort = ensureStarted()
        val prev = streamRoutes[itemId]
        streamRoutes[itemId] = StreamRoute(
            upstreamUrl = upstreamUrl,
            mediaSourceId = mediaSourceId,
            isPreroll = isPreroll,
            urlRefresher = urlRefresher,
            headerTimeoutMs = headerTimeoutMs.coerceAtLeast(1_000L),
        )
        if (prev != null && prev.upstreamUrl != upstreamUrl) {
            resolvedDirectUrls.remove(metaCacheKey(itemId, mediaSourceId))
        }
        if (!isPreroll) {
            resetStatsForItem(itemId)
            lastUpstreamStatusByItem.remove(itemId)
        }
        itemBytesForwarded[itemId] = AtomicLong(0L)
        val seq = routeSeq.incrementAndGet()
        return "http://127.0.0.1:$boundPort/$token/v/$itemId?s=$seq"
    }

    private fun metaCacheKey(itemId: String, mediaSourceId: String): String =
        if (mediaSourceId.isNotBlank()) "$itemId::$mediaSourceId" else itemId

    private fun recordKnownStreamMeta(
        itemId: String,
        mediaSourceId: String,
        totalLength: Long,
        contentType: String?,
    ) {
        if (totalLength <= 0L) return
        val key = metaCacheKey(itemId, mediaSourceId)
        val existing = knownStreamMeta[key]
        val mergedCt = contentType?.takeIf { it.isNotBlank() } ?: existing?.contentType
        knownStreamMeta[key] = KnownStreamMeta(
            totalLength = totalLength,
            contentType = mergedCt,
            updatedAtMs = clockMs(),
        )
    }

    private fun lookupKnownStreamMeta(itemId: String, mediaSourceId: String): KnownStreamMeta? {
        val key = metaCacheKey(itemId, mediaSourceId)
        val cached = knownStreamMeta[key] ?: return null
        val age = clockMs() - cached.updatedAtMs
        if (age in 0L..DIRECT_URL_CACHE_TTL_MS && cached.totalLength > 0L) {
            return cached
        }
        knownStreamMeta.remove(key, cached)
        return null
    }

    /**
     * 0.4.18 主动中止残留的上游连接（切集、重开流或重置播放前调用），
     * 防止旧连接继续占带宽或与新会话撞 superseded_playback 403。
     */
    fun abortActiveUpstreams(itemId: String? = null) = cancelUpstreams(itemId, emptySet())

    // Only prerolls use the staging pump. Keep exact matches in BOTH call registries.
    fun prepareForPlayback(itemId: String, mediaSourceId: String, upstreamUrl: String) {
        val keep = inFlightTransfers.filter {
            mediaSourceId.isNotBlank() && it.reusableFor(itemId, mediaSourceId, upstreamUrl)
        }.mapTo(mutableSetOf()) { it.call }
        cancelUpstreams(null, keep)
    }

    private fun cancelUpstreams(itemId: String?, keep: Set<Call>) {
        val toCancel = activeCalls.entries
            .filter { it.key !in keep && (itemId == null || it.value == itemId) }
            .map { it.key }
        for (call in toCancel) {
            activeCalls.remove(call)
            try {
                call.cancel()
            } catch (_: Exception) {
            }
        }
        for (t in inFlightTransfers) {
            if (t.call !in keep && (itemId == null || t.itemId == itemId)) {
                try {
                    t.call.cancel()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun lastUpstreamStatusForItem(itemId: String): Int? = lastUpstreamStatusByItem[itemId]

    fun bytesForwardedForItem(itemId: String): Long =
        itemBytesForwarded[itemId]?.get() ?: 0L

    fun resetStatsForItem(itemId: String) {
        synchronized(statsLock) {
            statsItemId = itemId
            startupRequestCount.set(0)
            startupTtfbList.clear()
            startupShortTermHitBytes.set(0L)
            startupResumeCacheHitBytes.set(0L)
            startupNetworkBytes.set(0L)
        }
    }

    fun getConnectionStats(itemId: String): ProxyConnectionStats {
        synchronized(statsLock) {
            val qBytes = queuedWriteBytes.get().coerceAtLeast(0L)
            if (itemId != statsItemId) {
                return ProxyConnectionStats(writeQueueBytes = qBytes)
            }
            return ProxyConnectionStats(
                requestCount = startupRequestCount.get(),
                ttfbMsList = startupTtfbList.toList(),
                writeQueueBytes = qBytes,
                shortTermHitBytes = startupShortTermHitBytes.get(),
                resumeCacheHitBytes = startupResumeCacheHitBytes.get(),
                networkBytes = startupNetworkBytes.get(),
            )
        }
    }

    fun stop() {
        val sock: ServerSocket?
        val pool: ThreadPoolExecutor?
        val writer: Thread?
        synchronized(lock) {
            sock = serverSocket
            serverSocket = null
            pool = executor
            executor = null
            acceptThread = null
            writer = cacheWriterThread
            cacheWriterThread = null
        }
        try {
            sock?.close()
        } catch (_: Exception) {
        }
        for (call in activeCalls.keys) {
            try {
                call.cancel()
            } catch (_: Exception) {
            }
        }
        activeCalls.clear()
        inFlightTransfers.clear()
        resolvedDirectUrls.clear()
        knownStreamMeta.clear()
        writeQueue.clear()
        queuedWriteBytes.set(0L)
        writer?.interrupt()
        pool?.shutdownNow()
    }

    private fun acceptLoop(socket: ServerSocket, pool: ThreadPoolExecutor) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                break
            }
            try {
                pool.execute { handleClient(client) }
            } catch (_: RejectedExecutionException) {
                try {
                    sendSimpleResponse(client, 503, "Service Unavailable")
                } catch (_: Exception) {
                } finally {
                    try {
                        client.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun findAndAttachInFlight(
        itemId: String,
        route: StreamRoute,
        reqStart: Long,
    ): InFlightTransfer? {
        for (t in inFlightTransfers) {
            if (!t.reusableFor(itemId, route.mediaSourceId, route.upstreamUrl)) continue
            val matches = if (t.headersReady) {
                t.startOffset <= reqStart && reqStart <= t.startOffset + t.writtenBytes
            } else {
                t.startOffset == reqStart
            }
            if (matches && t.attachConsumer()) {
                return t
            }
        }
        return null
    }

    private fun startCoalescedInFlight(
        route: StreamRoute,
        itemId: String,
        reqStart: Long,
        reqEnd: Long?,
        shortTermCache: ShortTermRangeCache,
    ): InFlightTransfer? {
        val rangeHeader = if (reqEnd != null) "bytes=$reqStart-$reqEnd" else "bytes=$reqStart-"
        val reqBuilder = Request.Builder()
            .url(route.upstreamUrl)
            .get()
            .header("Range", rangeHeader)
            .header("Accept-Encoding", "identity")
        if (route.isPreroll) {
            reqBuilder.header(HEADER_PREROLL, "1")
        }
        val call = streamClient.newCall(reqBuilder.build())
        val stagingFile = shortTermCache.createStagingFile(itemId, route.mediaSourceId)
        val transfer = InFlightTransfer(
            itemId = itemId,
            mediaSourceId = route.mediaSourceId,
            startOffset = reqStart,
            upstreamUrl = route.upstreamUrl,
            stagingFile = stagingFile,
            call = call,
        )
        inFlightTransfers.add(transfer)
        activeCalls[call] = itemId

        val pumpThread = Thread({
            var written = 0L
            var committed = false
            try {
                call.execute().use { resp ->
                    lastUpstreamStatusByItem[itemId] = resp.code
                    val startOff = if (resp.code == 206) {
                        parseContentRangeStart(resp.header("Content-Range")) ?: -1L
                    } else {
                        0L
                    }
                    val totalLen = parseTotalLength(
                        resp.header("Content-Range"),
                        resp.header("Content-Length"),
                        startOff,
                    )
                    if (startOff != reqStart || (resp.code != 200 && resp.code != 206)) {
                        transfer.markDone(isError = true)
                        return@use
                    }
                    transfer.markHeadersReady(
                        code = resp.code,
                        totalLen = totalLen,
                        ct = resp.header("Content-Type"),
                        et = resp.header("ETag"),
                        lm = resp.header("Last-Modified"),
                    )
                    val bodyStream = resp.body?.byteStream()
                    if (bodyStream == null) {
                        transfer.markDone(isError = true)
                        return@use
                    }
                    FileOutputStream(stagingFile).use { fos ->
                        val buf = ByteArray(STREAM_BUFFER_SIZE)
                        var cursor = reqStart
                        val maxCap = ShortTermRangeCache.DEFAULT_MAX_BYTES_PER_ITEM
                        while (written < maxCap) {
                            if (transfer.consumerCount() <= 0) {
                                call.cancel()
                                break
                            }
                            val toRead = min(buf.size.toLong(), maxCap - written).toInt()
                            val n = bodyStream.read(buf, 0, toRead)
                            if (n == -1) break
                            fos.write(buf, 0, n)
                            fos.flush()
                            written += n.toLong()
                            upstreamBytesTransferred.addAndGet(n.toLong())
                            transfer.advanceWritten(written)
                            if (resumeByteCache != null && totalLen > 0L) {
                                enqueueCacheWrite(
                                    itemId = itemId,
                                    mediaSourceId = route.mediaSourceId,
                                    offset = cursor,
                                    data = buf,
                                    len = n,
                                    etag = transfer.etag,
                                    lastMod = transfer.lastModified,
                                    totalLength = totalLen,
                                    contentType = transfer.contentType,
                                )
                            }
                            cursor += n.toLong()
                        }
                    }
                    if (written > 0L && totalLen > 0L && !call.isCanceled()) {
                        committed = shortTermCache.commitSegmentFile(
                            itemId = itemId,
                            mediaSourceId = route.mediaSourceId,
                            streamStart = reqStart,
                            length = written,
                            file = stagingFile,
                            totalLength = totalLen,
                            etag = transfer.etag,
                            lastModified = transfer.lastModified,
                            contentType = transfer.contentType,
                        )
                    }
                    transfer.markDone(isError = false)
                }
            } catch (_: Exception) {
                if (written > 0L && transfer.totalLength > 0L && !committed && !call.isCanceled()) {
                    committed = shortTermCache.commitSegmentFile(
                        itemId = itemId,
                        mediaSourceId = route.mediaSourceId,
                        streamStart = reqStart,
                        length = written,
                        file = stagingFile,
                        totalLength = transfer.totalLength,
                        etag = transfer.etag,
                        lastModified = transfer.lastModified,
                        contentType = transfer.contentType,
                    )
                }
                transfer.markDone(isError = written <= 0L)
            } finally {
                activeCalls.remove(call)
                inFlightTransfers.remove(transfer)
                if (!committed && transfer.consumerCount() <= 0) {
                    stagingFile.delete()
                }
            }
        }, "LocalStreamProxy-Pump-$itemId")
        pumpThread.isDaemon = true
        pumpThread.start()
        return transfer
    }

    private fun streamFromInFlight(
        transfer: InFlightTransfer,
        client: Socket,
        route: StreamRoute,
        itemId: String,
        reqStart: Long,
        reqEnd: Long?,
        hasRangeHeader: Boolean,
        countAsShortTermHit: Boolean,
        t0: Long,
        prefix: ShortTermReadPlan.PartialHit? = null,
    ): Boolean {
        try {
            if (!transfer.awaitHeaders()) {
                return false
            }
            val total = transfer.totalLength
            if (total <= 0L) return false
            if (prefix != null) {
                val meta = prefix.meta
                if (prefix.totalLength != total ||
                    (!meta.etag.isNullOrBlank() && !transfer.etag.isNullOrBlank() && meta.etag != transfer.etag) ||
                    (!meta.lastModified.isNullOrBlank() && !transfer.lastModified.isNullOrBlank() && meta.lastModified != transfer.lastModified)
                ) return false
            }
            val effectiveEnd = min(reqEnd ?: (total - 1L), total - 1L)
            if (effectiveEnd < reqStart) return false
            val contentLen = effectiveEnd - reqStart + 1L

            val ttfb = (clockMs() - t0).coerceAtLeast(0L)
            recordRequestTtfb(itemId, ttfb)

            val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
            val headerText = buildString {
                if (hasRangeHeader) {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Range: bytes ").append(reqStart).append('-')
                        .append(effectiveEnd).append('/').append(total).append("\r\n")
                } else {
                    append("HTTP/1.1 200 OK\r\n")
                }
                append("Content-Length: ").append(contentLen).append("\r\n")
                if (!transfer.contentType.isNullOrBlank()) {
                    append("Content-Type: ").append(transfer.contentType).append("\r\n")
                }
                append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
            }
            out.write(headerText.toByteArray(Charsets.ISO_8859_1))
            if (prefix != null) streamSlices(prefix.prefixSlices, out, itemId, isShortTerm = true)
            out.flush()

            var cursor = prefix?.upstreamStart ?: reqStart
            val buf = ByteArray(STREAM_BUFFER_SIZE)
            var raf: RandomAccessFile? = null
            try {
                while (cursor <= effectiveEnd) {
                    var availableEnd: Long
                    var isDone: Boolean
                    synchronized(transfer.monitor) {
                        while (true) {
                            availableEnd = transfer.startOffset + transfer.writtenBytes - 1L
                            isDone = transfer.completed
                            if (cursor <= availableEnd || isDone) break
                            try {
                                transfer.monitor.wait(1_000L)
                            } catch (_: InterruptedException) {
                                return true
                            }
                        }
                    }
                    if (cursor <= availableEnd) {
                        if (raf == null && transfer.stagingFile.exists()) {
                            raf = RandomAccessFile(transfer.stagingFile, "r")
                        }
                        val reader = raf ?: break
                        val toRead = min(
                            buf.size.toLong(),
                            min(effectiveEnd, availableEnd) - cursor + 1L,
                        ).toInt()
                        reader.seek(cursor - transfer.startOffset)
                        val n = reader.read(buf, 0, toRead)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        itemBytesForwarded[itemId]?.addAndGet(n.toLong())
                        if (countAsShortTermHit) {
                            recordShortTermHitBytes(itemId, n.toLong())
                        } else if (!route.isPreroll) {
                            recordNetworkBytes(itemId, n.toLong())
                        }
                        cursor += n.toLong()
                    } else if (isDone) {
                        break
                    }
                }
            } finally {
                try {
                    raf?.close()
                } catch (_: Exception) {
                }
            }

            // If the real playback needs more bytes beyond what the in-flight transfer downloaded,
            // seamlessly fetch the remainder from upstream within the SAME HTTP 206 response!
            if (cursor <= effectiveEnd && !route.isPreroll) {
                val remRange = "bytes=$cursor-$effectiveEnd"
                var remCall: Call? = null
                try {
                    val (activeRemCall, resp) = executeUpstreamWithRecovery(
                        itemId = itemId,
                        initialRoute = route,
                        method = "GET",
                        rangeHeader = remRange,
                        ifRangeHeader = null,
                        onCallCreated = { remCall = it },
                    )
                    resp.use {
                        lastUpstreamStatusByItem[itemId] = it.code
                        if (it.code == 206 && parseContentRangeStart(it.header("Content-Range")) == cursor) {
                            val bodyStream = it.body?.byteStream()
                            if (bodyStream != null) {
                                out.flush()
                                streamAndCacheBody(
                                    bodyStream = bodyStream,
                                    out = client.getOutputStream(),
                                    call = activeRemCall,
                                    itemId = itemId,
                                    route = route,
                                    mediaSourceId = route.mediaSourceId,
                                    startOffset = cursor,
                                    etag = it.header("ETag"),
                                    lastMod = it.header("Last-Modified"),
                                    totalLength = total,
                                    contentType = it.header("Content-Type"),
                                    recordShortTerm = true,
                                    onCallReplaced = { c -> remCall = c },
                                )
                            }
                        }
                    }
                } finally {
                    remCall?.let { activeCalls.remove(it) }
                }
            }
            out.flush()
            return true
        } catch (_: IOException) {
            return true
        } finally {
            val remaining = transfer.detachConsumer()
            if (remaining <= 0 && !transfer.completed) {
                transfer.call.cancel()
            }
        }
    }

    private fun handleClient(client: Socket) {
        var upstreamCall: Call? = null
        try {
            client.tcpNoDelay = true
            try {
                client.sendBufferSize = 1024 * 1024
                client.receiveBufferSize = 256 * 1024
            } catch (_: Exception) {
            }
            client.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(client.getInputStream()), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                sendSimpleResponse(client, 400, "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            if (method != "GET" && method != "HEAD") {
                sendSimpleResponse(client, 405, "Method Not Allowed")
                return
            }
            val rawPath = parts[1].substringBefore("?")
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            // Expected path: /<token>/v/<itemId>
            val segments = rawPath.trimStart('/').split('/')
            if (segments.size < 3 || segments[1] != "v") {
                sendSimpleResponse(client, 403, "Forbidden")
                return
            }
            val reqToken = segments[0]
            if (reqToken != token) {
                sendSimpleResponse(client, 403, "Forbidden")
                return
            }
            val itemId = segments[2]
            val route = streamRoutes[itemId]
            if (route == null || route.upstreamUrl.isBlank()) {
                sendSimpleResponse(client, 404, "Not Found")
                return
            }

            val rangeHeader = headers["range"]
            val parsedRange = parseByteRange(rangeHeader)
            val shortTerm = shortTermRangeCache
            val resumeCache = resumeByteCache
            val t0 = clockMs()

            // 0. Local 0ms HEAD response when totalLength/Content-Type is already known (saves 1 network RTT)
            if (method == "HEAD") {
                val known = lookupKnownStreamMeta(itemId, route.mediaSourceId)
                if (known != null) {
                    val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                    recordRequestTtfb(itemId, ttfb)
                    val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
                    val headerText = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Length: ").append(known.totalLength).append("\r\n")
                        if (!known.contentType.isNullOrBlank()) {
                            append("Content-Type: ").append(known.contentType).append("\r\n")
                        }
                        append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
                    }
                    out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    return
                }
            }

            if (method == "GET" && route.mediaSourceId.isNotBlank()) {
                val reqStart = parsedRange?.first ?: 0L
                val reqEnd = parsedRange?.second

                // 1. Short-term arbitrary range cache (shared with preroll, 48MB/item, 10min TTL)
                if (shortTerm != null) {
                    when (val plan = shortTerm.planRead(itemId, route.mediaSourceId, reqStart, reqEnd)) {
                        is ShortTermReadPlan.FullHit -> {
                            recordKnownStreamMeta(itemId, route.mediaSourceId, plan.meta.totalLength, plan.meta.contentType)
                            val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                            recordRequestTtfb(itemId, ttfb)
                            serveFullSlices(
                                client = client,
                                slices = plan.slices,
                                rangeStart = plan.rangeStart,
                                rangeEndInclusive = plan.rangeEndInclusive,
                                total = plan.meta.totalLength,
                                contentType = plan.meta.contentType,
                                hasRangeHeader = rangeHeader != null,
                                itemId = itemId,
                                isShortTerm = true,
                            )
                            return
                        }
                        is ShortTermReadPlan.PartialHit -> {
                            val pending = findAndAttachInFlight(itemId, route, plan.upstreamStart)
                            if (pending != null && streamFromInFlight(
                                    pending, client, route, itemId, reqStart, reqEnd, rangeHeader != null,
                                    countAsShortTermHit = true, t0 = t0, prefix = plan,
                                )) return
                            recordKnownStreamMeta(itemId, route.mediaSourceId, plan.totalLength, plan.meta.contentType)
                            val remRange = if (plan.upstreamEndInclusive != null) {
                                "bytes=${plan.upstreamStart}-${plan.upstreamEndInclusive}"
                            } else {
                                "bytes=${plan.upstreamStart}-"
                            }
                            // Launch upstream fetch concurrently while immediately serving cached prefix at 0ms TTFB
                            val partialCallRef = java.util.concurrent.atomic.AtomicReference<Call?>(null)
                            val upstreamFuture = partialUpstreamExecutor.submit(
                                java.util.concurrent.Callable<Pair<Call, Response>> {
                                    executeUpstreamWithRecovery(
                                        itemId = itemId,
                                        initialRoute = route,
                                        method = "GET",
                                        rangeHeader = remRange,
                                        ifRangeHeader = null,
                                        onCallCreated = { c ->
                                            partialCallRef.set(c)
                                            upstreamCall = c
                                        },
                                    )
                                },
                            )
                            val respEnd = plan.upstreamEndInclusive ?: (plan.totalLength - 1L)
                            val respLen = respEnd - reqStart + 1L
                            val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                            recordRequestTtfb(itemId, ttfb)
                            val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
                            val headerText = buildString {
                                if (rangeHeader != null) {
                                    append("HTTP/1.1 206 Partial Content\r\n")
                                    append("Content-Range: bytes ").append(reqStart).append('-')
                                        .append(respEnd).append('/').append(plan.totalLength).append("\r\n")
                                } else {
                                    append("HTTP/1.1 200 OK\r\n")
                                }
                                append("Content-Length: ").append(respLen).append("\r\n")
                                val ct = plan.meta.contentType
                                if (!ct.isNullOrBlank()) append("Content-Type: ").append(ct).append("\r\n")
                                append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
                            }
                            try {
                                out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                                streamSlices(plan.prefixSlices, out, itemId, isShortTerm = true)
                                out.flush()
                            } catch (downstreamErr: IOException) {
                                upstreamFuture.cancel(true)
                                partialCallRef.get()?.cancel()
                                upstreamCall?.cancel()
                                throw downstreamErr
                            }
                            val (call, resp) = try {
                                upstreamFuture.get()
                            } catch (execErr: java.util.concurrent.ExecutionException) {
                                throw (execErr.cause as? Exception ?: execErr)
                            }
                            resp.use {
                                lastUpstreamStatusByItem[itemId] = resp.code
                                if (resp.code == 206) {
                                    val bodyStream = resp.body?.byteStream()
                                    if (bodyStream != null) {
                                        out.flush()
                                        streamAndCacheBody(
                                            bodyStream = bodyStream,
                                            out = client.getOutputStream(),
                                            call = call,
                                            itemId = itemId,
                                            route = route,
                                            mediaSourceId = route.mediaSourceId,
                                            startOffset = plan.upstreamStart,
                                            expectedEndInclusive = respEnd,
                                            etag = resp.header("ETag"),
                                            lastMod = resp.header("Last-Modified"),
                                            totalLength = plan.totalLength,
                                            contentType = resp.header("Content-Type") ?: plan.meta.contentType,
                                            recordShortTerm = true,
                                            onCallReplaced = { upstreamCall = it },
                                        )
                                    }
                                    out.flush()
                                }
                            }
                            return
                        }
                        ShortTermReadPlan.Miss -> Unit
                    }

                    // 2. Live in-flight coalescing: join active download instead of restarting
                    val joined = findAndAttachInFlight(itemId, route, reqStart)
                    if (joined != null) {
                        val served = streamFromInFlight(
                            transfer = joined,
                            client = client,
                            route = route,
                            itemId = itemId,
                            reqStart = reqStart,
                            reqEnd = reqEnd,
                            hasRangeHeader = rangeHeader != null,
                            countAsShortTermHit = true,
                            t0 = t0,
                        )
                        if (served) return
                    }
                }

                // 3. Long-term ResumeByteCache (3 items / 150MB)
                if (resumeCache != null) {
                    when (val plan = resumeCache.planRead(itemId, route.mediaSourceId, reqStart, reqEnd)) {
                        is CacheReadPlan.FullHit -> {
                            val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                            recordRequestTtfb(itemId, ttfb)
                            serveFullSlices(
                                client = client,
                                slices = plan.slices,
                                rangeStart = plan.rangeStart,
                                rangeEndInclusive = plan.rangeEndInclusive,
                                total = plan.meta.totalLength,
                                contentType = plan.meta.contentType,
                                hasRangeHeader = rangeHeader != null,
                                itemId = itemId,
                                isShortTerm = false,
                            )
                            return
                        }
                        is CacheReadPlan.PartialHit -> {
                            val remRange = if (plan.upstreamEndInclusive != null) {
                                "bytes=${plan.upstreamStart}-${plan.upstreamEndInclusive}"
                            } else {
                                "bytes=${plan.upstreamStart}-"
                            }
                            val (call, resp) = executeUpstreamWithRecovery(
                                itemId = itemId,
                                initialRoute = route,
                                method = "GET",
                                rangeHeader = remRange,
                                ifRangeHeader = null,
                                onCallCreated = { upstreamCall = it },
                            )
                            resp.use {
                                lastUpstreamStatusByItem[itemId] = resp.code
                                val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                                recordRequestTtfb(itemId, ttfb)
                                val etag = resp.header("ETag")
                                val lastMod = resp.header("Last-Modified")
                                val contentRange = resp.header("Content-Range")
                                val upstreamTotal = parseTotalLength(contentRange, resp.header("Content-Length"), plan.upstreamStart)
                                val metaMismatch = (upstreamTotal > 0L && upstreamTotal != plan.totalLength) ||
                                    (!plan.meta.etag.isNullOrBlank() && !etag.isNullOrBlank() && plan.meta.etag != etag) ||
                                    (!plan.meta.lastModified.isNullOrBlank() && !lastMod.isNullOrBlank() && plan.meta.lastModified != lastMod)
                                if (resp.code == 206 && !metaMismatch) {
                                    val respEnd = plan.upstreamEndInclusive ?: (plan.totalLength - 1L)
                                    val respLen = respEnd - reqStart + 1L
                                    val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
                                    val headerText = buildString {
                                        if (rangeHeader != null) {
                                            append("HTTP/1.1 206 Partial Content\r\n")
                                            append("Content-Range: bytes ").append(reqStart).append('-')
                                                .append(respEnd).append('/').append(plan.totalLength).append("\r\n")
                                        } else {
                                            append("HTTP/1.1 200 OK\r\n")
                                        }
                                        append("Content-Length: ").append(respLen).append("\r\n")
                                        val ct = resp.header("Content-Type") ?: plan.meta.contentType
                                        if (!ct.isNullOrBlank()) append("Content-Type: ").append(ct).append("\r\n")
                                        append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
                                    }
                                    out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                                    streamSlices(plan.prefixSlices, out, itemId, isShortTerm = false)
                                    val bodyStream = resp.body?.byteStream()
                                    if (bodyStream != null) {
                                        recordKnownStreamMeta(itemId, route.mediaSourceId, plan.totalLength, resp.header("Content-Type") ?: plan.meta.contentType)
                                        out.flush()
                                        streamAndCacheBody(
                                            bodyStream = bodyStream,
                                            out = client.getOutputStream(),
                                            call = call,
                                            itemId = itemId,
                                            route = route,
                                            mediaSourceId = route.mediaSourceId,
                                            startOffset = plan.upstreamStart,
                                            expectedEndInclusive = respEnd,
                                            etag = etag,
                                            lastMod = lastMod,
                                            totalLength = plan.totalLength,
                                            contentType = resp.header("Content-Type"),
                                            recordShortTerm = true,
                                            onCallReplaced = { upstreamCall = it },
                                        )
                                    }
                                    out.flush()
                                    return
                                }
                                if (metaMismatch && upstreamTotal > 0L) {
                                    resumeCache.validateOrReset(itemId, route.mediaSourceId, etag, lastMod, upstreamTotal, resp.header("Content-Type"))
                                }
                            }
                        }
                        CacheReadPlan.Miss -> Unit
                    }
                }

                // 4. Preroll requests run through coalesced InFlightTransfer so real playback can join live
                if (route.isPreroll && shortTerm != null) {
                    val transfer = startCoalescedInFlight(
                        route = route,
                        itemId = itemId,
                        reqStart = reqStart,
                        reqEnd = reqEnd,
                        shortTermCache = shortTerm,
                    )
                    if (transfer != null) {
                        val served = streamFromInFlight(
                            transfer = transfer,
                            client = client,
                            route = route,
                            itemId = itemId,
                            reqStart = reqStart,
                            reqEnd = reqEnd,
                            hasRangeHeader = rangeHeader != null,
                            countAsShortTermHit = false,
                            t0 = t0,
                        )
                        if (served) return
                    }
                }
            }

            // 5. Normal upstream request (with 6.5s header-timeout retry + 403 auto-resign + 502/503 recovery)
            val (call, resp) = executeUpstreamWithRecovery(
                itemId = itemId,
                initialRoute = route,
                method = method,
                rangeHeader = rangeHeader,
                ifRangeHeader = headers["if-range"],
                onCallCreated = { upstreamCall = it },
            )

            resp.use {
                lastUpstreamStatusByItem[itemId] = resp.code
                val ttfb = (clockMs() - t0).coerceAtLeast(0L)
                recordRequestTtfb(itemId, ttfb)

                val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
                val reason = resp.message.ifBlank { defaultReason(resp.code) }
                val headerText = buildString {
                    append("HTTP/1.1 ").append(resp.code).append(' ').append(reason).append("\r\n")
                    for (name in PASSTHROUGH_HEADERS) {
                        val value = resp.header(name)
                        if (!value.isNullOrBlank()) {
                            append(name).append(": ").append(value).append("\r\n")
                        }
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                out.flush()

                if (method == "HEAD" && resp.code == 200) {
                    val headLen = resp.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                    recordKnownStreamMeta(itemId, route.mediaSourceId, headLen, resp.header("Content-Type"))
                }

                if (method != "HEAD") {
                    val bodyStream = resp.body?.byteStream()
                    if (bodyStream != null) {
                        val canCache = route.mediaSourceId.isNotBlank() && (resp.code == 200 || resp.code == 206)
                        val startOffset = if (resp.code == 206) {
                            parseContentRangeStart(resp.header("Content-Range")) ?: (parsedRange?.first ?: 0L)
                        } else {
                            0L
                        }
                        val totalLen = parseTotalLength(
                            resp.header("Content-Range"),
                            resp.header("Content-Length"),
                            startOffset,
                        )
                        val expectedEndInclusive = parseExpectedEndInclusive(
                            contentRange = resp.header("Content-Range"),
                            contentLength = resp.header("Content-Length"),
                            startOffset = startOffset,
                            totalLength = totalLen,
                        )
                        if (resp.code == 200 || resp.code == 206) {
                            recordKnownStreamMeta(itemId, route.mediaSourceId, totalLen, resp.header("Content-Type"))
                        }
                        out.flush()
                        streamAndCacheBody(
                            bodyStream = bodyStream,
                            out = client.getOutputStream(),
                            call = call,
                            itemId = itemId,
                            route = route,
                            mediaSourceId = if (canCache) route.mediaSourceId else "",
                            startOffset = startOffset,
                            expectedEndInclusive = expectedEndInclusive,
                            etag = resp.header("ETag"),
                            lastMod = resp.header("Last-Modified"),
                            totalLength = totalLen,
                            contentType = resp.header("Content-Type"),
                            recordShortTerm = canCache && shortTerm != null,
                            onCallReplaced = { upstreamCall = it },
                        )
                        out.flush()
                    }
                }
            }
        } catch (_: IOException) {
            upstreamCall?.cancel()
        } catch (_: Exception) {
            upstreamCall?.cancel()
        } finally {
            upstreamCall?.let { activeCalls.remove(it) }
            try {
                client.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * 统一上游执行器（支持 302 终链缓存 + 第三方服通用容错）：
     * 1. 302 终链短时缓存：首次 302 落地后缓存最终直链（10 分钟 TTL），后续 Range/Seek 直连网盘/CDN，
     *    遇到 401/403/404/410 或网络异常自动清缓存回源刷新；
     * 2. 首字节/响应头保护超时（自家服 6.5s / 第三方服 15s，拿头后即撤除），超时/网络抖动自动重试 1 次；
     * 3. 上游 401/403/410 自动静默调用 urlRefresher 刷新直链并重放同一 Range；
     * 4. 上游 429/502/503/504 短暂退避后重试 1 次。
     */
    private fun executeUpstreamWithRecovery(
        itemId: String,
        initialRoute: StreamRoute,
        method: String,
        rangeHeader: String?,
        ifRangeHeader: String?,
        onCallCreated: (Call) -> Unit,
    ): Pair<Call, Response> {
        var currentRoute = streamRoutes[itemId] ?: initialRoute
        var bypassDirectCache = false
        var refreshedViaCallback = false
        var retriedTransient = false

        while (true) {
            val cacheKey = metaCacheKey(itemId, currentRoute.mediaSourceId)
            val cachedDirect = if (!bypassDirectCache) lookupCachedDirectUrl(cacheKey, currentRoute.upstreamUrl) else null
            val targetUrl = cachedDirect ?: currentRoute.upstreamUrl
            val usedCachedDirectUrl = cachedDirect != null

            val reqBuilder = Request.Builder()
                .url(targetUrl)
                .header("Accept-Encoding", "identity")
            if (method == "HEAD") {
                reqBuilder.head()
            } else {
                reqBuilder.get()
            }
            rangeHeader?.let { reqBuilder.header("Range", it) }
            ifRangeHeader?.let { reqBuilder.header("If-Range", it) }
            if (currentRoute.isPreroll && !usedCachedDirectUrl) {
                reqBuilder.header(HEADER_PREROLL, "1")
            }

            val call = streamClient.newCall(reqBuilder.build())
            onCallCreated(call)
            activeCalls[call] = itemId

            val headerTimedOut = AtomicBoolean(false)
            val guardTask = headerTimeoutScheduler.schedule(
                {
                    headerTimedOut.set(true)
                    try {
                        call.cancel()
                    } catch (_: Exception) {
                    }
                },
                currentRoute.headerTimeoutMs,
                TimeUnit.MILLISECONDS,
            )

            val resp = try {
                call.execute()
            } catch (e: IOException) {
                guardTask.cancel(false)
                activeCalls.remove(call)
                val wasTimeout = headerTimedOut.get()
                if (usedCachedDirectUrl && !currentRoute.isPreroll && (wasTimeout || !call.isCanceled())) {
                    resolvedDirectUrls.remove(cacheKey)
                    bypassDirectCache = true
                    continue
                }
                if (!retriedTransient && !currentRoute.isPreroll && (wasTimeout || !call.isCanceled())) {
                    retriedTransient = true
                    try {
                        Thread.sleep(UPSTREAM_RETRY_BACKOFF_MS)
                    } catch (_: InterruptedException) {
                        throw e
                    }
                    currentRoute = streamRoutes[itemId] ?: currentRoute
                    continue
                }
                throw e
            }
            guardTask.cancel(false)

            // If cached 302 direct URL expired or rejected (401/403/404/410), invalidate and fall back to origin once
            if (
                usedCachedDirectUrl &&
                (resp.code == 401 || resp.code == 403 || resp.code == 404 || resp.code == 410) &&
                !currentRoute.isPreroll
            ) {
                resp.close()
                activeCalls.remove(call)
                resolvedDirectUrls.remove(cacheKey)
                bypassDirectCache = true
                continue
            }

            // Origin auth/grant expiry (401/403/410): invoke urlRefresher once
            if (
                (resp.code == 401 || resp.code == 403 || resp.code == 410) &&
                !refreshedViaCallback &&
                !currentRoute.isPreroll
            ) {
                val refresher = currentRoute.urlRefresher
                if (refresher != null) {
                    refreshedViaCallback = true
                    resp.close()
                    activeCalls.remove(call)
                    resolvedDirectUrls.remove(cacheKey)
                    val newUrl = try {
                        refresher.invoke()?.takeIf { it.isNotBlank() }
                    } catch (_: Exception) {
                        null
                    }
                    if (newUrl != null) {
                        val updated = currentRoute.copy(upstreamUrl = newUrl)
                        streamRoutes[itemId] = updated
                        currentRoute = updated
                        bypassDirectCache = false
                        continue
                    }
                }
            }

            // Transient upstream errors (429/502/503/504): short backoff and retry once
            if (
                (resp.code == 429 || resp.code == 502 || resp.code == 503 || resp.code == 504) &&
                !retriedTransient &&
                !currentRoute.isPreroll
            ) {
                retriedTransient = true
                val retryAfterSec = resp.header("Retry-After")?.trim()?.toLongOrNull()
                val backoffMs = if (resp.code == 429 && retryAfterSec != null && retryAfterSec > 0L) {
                    min(retryAfterSec * 1_000L, MAX_RETRY_AFTER_BACKOFF_MS)
                } else {
                    UPSTREAM_RETRY_BACKOFF_MS
                }
                val isServerError = resp.code != 429
                resp.close()
                activeCalls.remove(call)
                if (isServerError) {
                    resolvedDirectUrls.remove(cacheKey)
                }
                try {
                    Thread.sleep(backoffMs)
                } catch (_: InterruptedException) {
                    throw IOException("Retry interrupted")
                }
                if (isServerError) {
                    val newUrl = currentRoute.urlRefresher?.let { r ->
                        try {
                            r.invoke()?.takeIf { it.isNotBlank() }
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (newUrl != null) {
                        val updated = currentRoute.copy(upstreamUrl = newUrl)
                        streamRoutes[itemId] = updated
                        currentRoute = updated
                    }
                }
                continue
            }

            // Cache final 302/307/308 redirect target on success so subsequent Ranges skip origin redirects
            if (resp.code in 200..299 && !usedCachedDirectUrl) {
                val finalUrl = resp.request.url.toString()
                if (finalUrl.isNotBlank() && finalUrl != currentRoute.upstreamUrl) {
                    resolvedDirectUrls[cacheKey] = CachedDirectUrl(
                        resolvedUrl = finalUrl,
                        originalUrl = currentRoute.upstreamUrl,
                        cachedAtMs = clockMs(),
                    )
                }
            }

            return call to resp
        }
    }

    private fun lookupCachedDirectUrl(cacheKey: String, expectedOriginalUrl: String): String? {
        val entry = resolvedDirectUrls[cacheKey] ?: return null
        val age = clockMs() - entry.cachedAtMs
        if (entry.originalUrl == expectedOriginalUrl && age in 0L..DIRECT_URL_CACHE_TTL_MS) {
            return entry.resolvedUrl
        }
        resolvedDirectUrls.remove(cacheKey, entry)
        return null
    }

    private fun serveFullSlices(
        client: Socket,
        slices: List<CachedSlice>,
        rangeStart: Long,
        rangeEndInclusive: Long,
        total: Long,
        contentType: String?,
        hasRangeHeader: Boolean,
        itemId: String,
        isShortTerm: Boolean,
    ) {
        val out = BufferedOutputStream(client.getOutputStream(), STREAM_BUFFER_SIZE)
        val contentLen = rangeEndInclusive - rangeStart + 1L
        val headerText = buildString {
            if (hasRangeHeader) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes ").append(rangeStart).append('-')
                    .append(rangeEndInclusive).append('/').append(total).append("\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Length: ").append(contentLen).append("\r\n")
            if (!contentType.isNullOrBlank()) {
                append("Content-Type: ").append(contentType).append("\r\n")
            }
            append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
        }
        out.write(headerText.toByteArray(Charsets.ISO_8859_1))
        streamSlices(slices, out, itemId, isShortTerm)
        out.flush()
    }

    private fun streamSlices(
        slices: List<CachedSlice>,
        out: BufferedOutputStream,
        itemId: String,
        isShortTerm: Boolean,
    ) {
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        for (slice in slices) {
            RandomAccessFile(slice.file, "r").use { raf ->
                raf.seek(slice.fileOffset)
                var remaining = slice.length
                while (remaining > 0L) {
                    val toRead = min(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    itemBytesForwarded[itemId]?.addAndGet(n.toLong())
                    if (isShortTerm) {
                        recordShortTermHitBytes(itemId, n.toLong())
                    } else {
                        recordResumeCacheHitBytes(itemId, n.toLong())
                    }
                    remaining -= n.toLong()
                }
            }
        }
    }

    private fun streamAndCacheBody(
        bodyStream: java.io.InputStream,
        out: java.io.OutputStream,
        call: Call,
        itemId: String,
        route: StreamRoute,
        mediaSourceId: String,
        startOffset: Long,
        expectedEndInclusive: Long = -1L,
        etag: String?,
        lastMod: String?,
        totalLength: Long,
        contentType: String?,
        recordShortTerm: Boolean = false,
        onCallReplaced: (Call) -> Unit = {},
    ) {
        var cursor = startOffset
        var currentBodyStream = bodyStream
        var currentCall = call
        val currentCallRef = AtomicReference<Call>(call)
        var activeResumeResp: Response? = null
        var resumeAttempts = 0
        val cache = resumeByteCache
        val shortTerm = if (recordShortTerm && mediaSourceId.isNotBlank() && totalLength > 0L) shortTermRangeCache else null
        val stFile = shortTerm?.createStagingFile(itemId, mediaSourceId)
        var stFos: FileOutputStream? = null
        var stWritten = 0L
        val stMax = min(ShortTermRangeCache.DEFAULT_MAX_BYTES_PER_ITEM, 2L * 1024L * 1024L)
        val resumeWriteCutoff = 2L * 1024L * 1024L

        // 128KB 池化零拷贝双缓冲：把 Okio 8KB 碎片聚合成 128KB 大块直接写入底层 SocketOutputStream，零二次拷贝/GC
        val chunkSize = 128 * 1024
        val poolSlots = 32
        val freePool = ArrayBlockingQueue<ByteArray>(poolSlots)
        repeat(poolSlots) { freePool.offer(ByteArray(chunkSize)) }
        val pipeQueue = ArrayBlockingQueue<Pair<ByteArray, Int>>(poolSlots + 2)
        val eofSentinel = ByteArray(0) to -1
        val downstreamErrRef = AtomicReference<IOException?>(null)
        val writerFuture = partialUpstreamExecutor.submit {
            try {
                while (true) {
                    val item = pipeQueue.take()
                    val len = item.second
                    if (len < 0) {
                        out.flush()
                        break
                    }
                    val data = item.first
                    out.write(data, 0, len)
                    if (pipeQueue.isEmpty()) {
                        out.flush()
                    }
                    freePool.offer(data)
                }
            } catch (e: IOException) {
                downstreamErrRef.compareAndSet(null, e)
                currentCallRef.get()?.cancel()
                pipeQueue.clear()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        try {
            if (stFile != null) {
                stFos = FileOutputStream(stFile)
            }
            var isFirstChunk = true
            while (true) {
                downstreamErrRef.get()?.let { throw it }
                var buf: ByteArray? = null
                while (buf == null) {
                    downstreamErrRef.get()?.let { throw it }
                    buf = freePool.poll(100, TimeUnit.MILLISECONDS)
                }

                // 聚合 Okio 8KB 碎片直到攒满 64KB（首块满 16KB 立刻发出保证首字节零延迟）
                var filled = 0
                var hitEofOrErr = false
                var upstreamError = false
                val targetFill = if (isFirstChunk) 16 * 1024 else chunkSize
                while (filled < targetFill) {
                    val n = try {
                        currentBodyStream.read(buf, filled, buf.size - filled)
                    } catch (readErr: IOException) {
                        downstreamErrRef.get()?.let { throw it }
                        if (currentCall.isCanceled()) throw readErr
                        upstreamError = true
                        hitEofOrErr = true
                        -1
                    }
                    if (n <= 0) {
                        hitEofOrErr = true
                        break
                    }
                    filled += n
                }

                if (filled > 0) {
                    isFirstChunk = false
                    upstreamBytesTransferred.addAndGet(filled.toLong())
                    itemBytesForwarded[itemId]?.addAndGet(filled.toLong())
                    recordNetworkBytes(itemId, filled.toLong())

                    if (stFos != null && stWritten < stMax) {
                        val take = min(filled.toLong(), stMax - stWritten).toInt()
                        if (take > 0) {
                            try {
                                stFos.write(buf, 0, take)
                                stWritten += take.toLong()
                            } catch (_: Exception) {
                                try {
                                    stFos.close()
                                } catch (_: Exception) {
                                }
                                stFos = null
                            }
                        }
                    }
                    // 仅前 2MB 头部写入 ResumeByteCache，正片长流不再与 mpv cache-on-disk 争抢闪存 I/O 与堆拷贝
                    if (cache != null && cursor < resumeWriteCutoff && mediaSourceId.isNotBlank() && totalLength > 0L) {
                        enqueueCacheWrite(
                            itemId = itemId,
                            mediaSourceId = mediaSourceId,
                            offset = cursor,
                            data = buf,
                            len = filled,
                            etag = etag,
                            lastMod = lastMod,
                            totalLength = totalLength,
                            contentType = contentType,
                        )
                    }

                    cursor += filled.toLong()
                    while (true) {
                        downstreamErrRef.get()?.let { throw it }
                        if (pipeQueue.offer(buf to filled, 100, TimeUnit.MILLISECONDS)) {
                            break
                        }
                    }
                } else {
                    freePool.offer(buf)
                }

                if (hitEofOrErr) {
                    val truncatedEof = !upstreamError &&
                        expectedEndInclusive >= 0L && cursor <= expectedEndInclusive
                    if (upstreamError || truncatedEof) {
                        val canResume = !route.isPreroll &&
                            !currentCall.isCanceled() &&
                            downstreamErrRef.get() == null &&
                            resumeAttempts < MAX_MIDSTREAM_RESUME_ATTEMPTS &&
                            (expectedEndInclusive < 0L || cursor <= expectedEndInclusive)
                        if (canResume) {
                            resumeAttempts++
                            try {
                                activeResumeResp?.close()
                            } catch (_: Exception) {
                            }
                            activeResumeResp = null
                            val nextRange = if (expectedEndInclusive >= 0L) {
                                "bytes=$cursor-$expectedEndInclusive"
                            } else {
                                "bytes=$cursor-"
                            }
                            val resumed = try {
                                executeUpstreamWithRecovery(
                                    itemId = itemId,
                                    initialRoute = route,
                                    method = "GET",
                                    rangeHeader = nextRange,
                                    ifRangeHeader = null,
                                    onCallCreated = { newCall ->
                                        currentCall = newCall
                                        currentCallRef.set(newCall)
                                        onCallReplaced(newCall)
                                    },
                                )
                            } catch (_: Exception) {
                                null
                            }
                            if (resumed != null) {
                                val (_, nextResp) = resumed
                                val resumedStart = parseContentRangeStart(nextResp.header("Content-Range"))
                                val nextStream = if (nextResp.code == 206 && resumedStart == cursor) {
                                    nextResp.body?.byteStream()
                                } else {
                                    null
                                }
                                if (nextStream != null) {
                                    activeResumeResp = nextResp
                                    currentBodyStream = nextStream
                                    continue
                                } else {
                                    nextResp.close()
                                }
                            }
                        }
                    }
                    break
                }
            }
        } finally {
            if (downstreamErrRef.get() == null) {
                try {
                    pipeQueue.offer(eofSentinel, 2, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            } else {
                writerFuture.cancel(true)
            }
            try {
                writerFuture.get(3, TimeUnit.SECONDS)
            } catch (_: Exception) {
                writerFuture.cancel(true)
            }
            try {
                activeResumeResp?.close()
            } catch (_: Exception) {
            }
            try {
                stFos?.close()
            } catch (_: Exception) {
            }
            if (shortTerm != null && stFile != null) {
                if (stWritten > 0L) {
                    shortTerm.commitSegmentFile(
                        itemId = itemId,
                        mediaSourceId = mediaSourceId,
                        streamStart = startOffset,
                        length = stWritten,
                        file = stFile,
                        totalLength = totalLength,
                        etag = etag,
                        lastModified = lastMod,
                        contentType = contentType,
                    )
                } else {
                    stFile.delete()
                }
            }
        }
    }

    private fun parseByteRange(rangeHeader: String?): Pair<Long, Long?>? {
        if (rangeHeader.isNullOrBlank()) return null
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val spec = trimmed.substring(6).substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash <= 0) return null
        val start = spec.substring(0, dash).trim().toLongOrNull() ?: return null
        val endStr = spec.substring(dash + 1).trim()
        val end = if (endStr.isEmpty()) null else endStr.toLongOrNull()
        return start to end
    }

    private fun parseContentRangeStart(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        val body = contentRange.substringAfter("bytes ", "").substringBefore('/')
        return body.substringBefore('-').trim().toLongOrNull()
    }

    private fun parseTotalLength(contentRange: String?, contentLength: String?, startOffset: Long): Long {
        if (!contentRange.isNullOrBlank()) {
            val totalStr = contentRange.substringAfter('/', "").trim()
            val total = totalStr.toLongOrNull()
            if (total != null && total > 0L) return total
        }
        val cl = contentLength?.trim()?.toLongOrNull()
        if (cl != null && cl > 0L && startOffset == 0L) return cl
        return -1L
    }

    private fun parseExpectedEndInclusive(
        contentRange: String?,
        contentLength: String?,
        startOffset: Long,
        totalLength: Long,
    ): Long {
        if (!contentRange.isNullOrBlank()) {
            val span = contentRange.substringAfter("bytes ", "").substringBefore('/').trim()
            val end = span.substringAfter('-', "").trim().toLongOrNull()
            if (end != null && end >= startOffset) return end
        }
        val cl = contentLength?.trim()?.toLongOrNull()
        if (cl != null && cl > 0L) return startOffset + cl - 1L
        if (totalLength > 0L) return totalLength - 1L
        return -1L
    }

    private fun recordRequestTtfb(itemId: String, ttfbMs: Long) {
        synchronized(statsLock) {
            if (itemId == statsItemId) {
                startupRequestCount.incrementAndGet()
                if (startupTtfbList.size < 10) {
                    startupTtfbList.add(ttfbMs)
                }
            }
        }
    }

    private fun recordShortTermHitBytes(itemId: String, bytes: Long) {
        if (itemId == statsItemId && bytes > 0L) {
            startupShortTermHitBytes.addAndGet(bytes)
        }
    }

    private fun recordResumeCacheHitBytes(itemId: String, bytes: Long) {
        if (itemId == statsItemId && bytes > 0L) {
            startupResumeCacheHitBytes.addAndGet(bytes)
        }
    }

    private fun recordNetworkBytes(itemId: String, bytes: Long) {
        if (itemId == statsItemId && bytes > 0L) {
            startupNetworkBytes.addAndGet(bytes)
        }
    }

    private fun sendSimpleResponse(client: Socket, code: Int, reason: String) {
        val out = client.getOutputStream()
        val resp = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun defaultReason(code: Int): String = when (code) {
        200 -> "OK"
        206 -> "Partial Content"
        302 -> "Found"
        403 -> "Forbidden"
        404 -> "Not Found"
        416 -> "Range Not Satisfiable"
        else -> "Status"
    }

    companion object {
        const val HEADER_PREROLL = "X-LG-Preroll"
        const val DEFAULT_MAX_WRITE_QUEUE_BYTES = 16L * 1024L * 1024L
        const val HEAD_PREFETCH_BYTES = 2L * 1024L * 1024L
        const val DEFAULT_UPSTREAM_HEADER_TIMEOUT_MS = 6_500L
        const val THIRD_PARTY_HEADER_TIMEOUT_MS = 15_000L
        const val DIRECT_URL_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val UPSTREAM_HEADER_TIMEOUT_MS = DEFAULT_UPSTREAM_HEADER_TIMEOUT_MS
        private const val UPSTREAM_RETRY_BACKOFF_MS = 250L
        private const val MAX_RETRY_AFTER_BACKOFF_MS = 2_000L
        private const val MAX_MIDSTREAM_RESUME_ATTEMPTS = 2
        private const val STREAM_BUFFER_SIZE = 128 * 1024
        private val PASSTHROUGH_HEADERS = listOf(
            "Content-Type",
            "Content-Length",
            "Content-Range",
            "Accept-Ranges",
        )

        private fun generateToken(): String =
            UUID.randomUUID().toString().replace("-", "")
    }
}

/**
 * Wraps the default SocketFactory so upstream HTTP/1.1 stream sockets start with a 1 MiB
 * TCP receive buffer and TCP_NODELAY, avoiding small default SO_RCVBUF caps on high-RTT links.
 */
private class HighThroughputSocketFactory(
    private val delegate: SocketFactory = SocketFactory.getDefault(),
) : SocketFactory() {
    private fun tune(socket: Socket): Socket = socket.apply {
        try {
            tcpNoDelay = true
            receiveBufferSize = 2 * 1024 * 1024
        } catch (_: Exception) {
        }
    }

    override fun createSocket(): Socket = tune(delegate.createSocket())
    override fun createSocket(host: String?, port: Int): Socket = tune(delegate.createSocket(host, port))
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        tune(delegate.createSocket(host, port, localHost, localPort))
    override fun createSocket(host: InetAddress?, port: Int): Socket = tune(delegate.createSocket(host, port))
    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        tune(delegate.createSocket(address, port, localAddress, localPort))
}
