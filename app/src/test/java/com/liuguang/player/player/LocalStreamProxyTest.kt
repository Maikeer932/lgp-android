package com.liuguang.player.player

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class LocalStreamProxyTest {
    private lateinit var upstream: MockWebServer
    private lateinit var proxy: LocalStreamProxy
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        upstream = MockWebServer()
        upstream.start()
        client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        proxy = LocalStreamProxy(client, maxConcurrentRequests = 4)
    }

    @After
    fun tearDown() {
        proxy.stop()
        upstream.shutdown()
    }

    @Test
    fun rejectsWrongTokenWith403() {
        val registeredUrl = proxy.registerStream("93094", upstream.url("/video.mkv").toString())
        val wrongUrl = registeredUrl.replace("/${proxy.token}/", "/wrongtoken123/")
        client.newCall(Request.Builder().url(wrongUrl).build()).execute().use { resp ->
            assertEquals(403, resp.code)
        }
        assertEquals(0, upstream.requestCount)
    }

    @Test
    fun forwardsRangeAndContentRangeVerbatim() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range")
                if (range == "bytes=100-199") {
                    val slice = payload.copyOfRange(100, 200)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes 100-199/1024")
                        .addHeader("Content-Type", "video/x-matroska")
                        .addHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(slice))
                }
                return MockResponse().setResponseCode(400)
            }
        }

        val proxyUrl = proxy.registerStream("93094", upstream.url("/video.mkv").toString())
        val req = Request.Builder()
            .url(proxyUrl)
            .header("Range", "bytes=100-199")
            .build()
        client.newCall(req).execute().use { resp ->
            assertEquals(206, resp.code)
            assertEquals("bytes 100-199/1024", resp.header("Content-Range"))
            assertEquals("video/x-matroska", resp.header("Content-Type"))
            assertEquals("bytes", resp.header("Accept-Ranges"))
            val bodyBytes = resp.body!!.bytes()
            assertEquals(100, bodyBytes.size)
            assertEquals(payload[100], bodyBytes[0])
            assertEquals(payload[199], bodyBytes[99])
        }

        val recorded = upstream.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("bytes=100-199", recorded.getHeader("Range"))

        val stats = proxy.getConnectionStats("93094")
        assertEquals(1, stats.requestCount)
        assertEquals(1, stats.ttfbMsList.size)
    }

    @Test
    fun cancelsUpstreamWhenDownstreamClosesEarly() {
        val totalBytes = 16 * 1024 * 1024 // 16 MB
        val largeBody = Buffer().write(ByteArray(totalBytes))
        upstream.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "video/mp4")
                .setBody(largeBody)
                .throttleBody(256L * 1024L, 100, TimeUnit.MILLISECONDS),
        )

        val proxyUrl = proxy.registerStream("93715", upstream.url("/large.mp4").toString())
        val path = proxyUrl.substringAfter("127.0.0.1:${proxy.port}")

        val startMs = System.currentTimeMillis()
        Socket("127.0.0.1", proxy.port).use { sock ->
            val out = sock.getOutputStream()
            out.write("GET $path HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            out.flush()
            val input = sock.getInputStream()
            val smallBuf = ByteArray(16 * 1024)
            var readTotal = 0
            while (readTotal < 8 * 1024) {
                val n = input.read(smallBuf)
                if (n <= 0) break
                readTotal += n
            }
            assertTrue("should receive initial response bytes", readTotal > 0)
        } // downstream closed immediately after reading ~8-16KB

        // Allow proxy thread to observe write failure & cancel upstream call
        Thread.sleep(500)
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("downstream close should abort promptly without draining 16MB", elapsedMs < 4000)
        assertTrue(
            "upstream bytes read (${proxy.totalUpstreamBytesRead}) must be far less than 16MB",
            proxy.totalUpstreamBytesRead < 4L * 1024L * 1024L,
        )

        // Proxy remains healthy and can still serve a subsequent request
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val nextUrl = proxy.registerStream("93715", upstream.url("/ping").toString())
        client.newCall(Request.Builder().url(nextUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("ok", resp.body!!.string())
        }
    }

    @Test
    fun prerollStreamSendsXlgPrerollHeaderWhileNormalDoesNot() {
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("preroll-data"))
        val prerollUrl = proxy.registerStream(
            itemId = "93715",
            upstreamUrl = upstream.url("/video.mp4").toString(),
            mediaSourceId = "ms1",
            isPreroll = true,
        )
        client.newCall(Request.Builder().url(prerollUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("preroll-data", resp.body!!.string())
        }
        val prerollReq = upstream.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("1", prerollReq.getHeader(LocalStreamProxy.HEADER_PREROLL))

        upstream.enqueue(MockResponse().setResponseCode(200).setBody("normal-data"))
        val normalUrl = proxy.registerStream(
            itemId = "93715",
            upstreamUrl = upstream.url("/video.mp4").toString(),
            mediaSourceId = "ms1",
            isPreroll = false,
        )
        client.newCall(Request.Builder().url(normalUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("normal-data", resp.body!!.string())
        }
        val normalReq = upstream.takeRequest(2, TimeUnit.SECONDS)!!
        assertNull(normalReq.getHeader(LocalStreamProxy.HEADER_PREROLL))
    }

    @Test
    fun asyncWriteQueueDropsBeyond16MbWithoutBlocking() {
        val tempDir: File = Files.createTempDirectory("lg-async-queue-test").toFile()
        val cache = ResumeByteCache(tempDir)
        // Simulate slow disk writer (200ms per chunk) with 16MB cap
        val slowProxy = LocalStreamProxy(
            baseClient = client,
            maxConcurrentRequests = 4,
            resumeByteCache = cache,
            maxWriteQueueBytes = LocalStreamProxy.DEFAULT_MAX_WRITE_QUEUE_BYTES,
            cacheWriteDelayMsForTest = 200L,
        )
        try {
            slowProxy.ensureStarted()
            val chunk = ByteArray(1024 * 1024) { 0x5A } // 1MB chunks
            val totalLength = 64L * 1024L * 1024L
            val t0 = System.currentTimeMillis()
            var accepted = 0
            var dropped = 0
            // Enqueue 24MB (exceeds 16MB cap) synchronously; must never block
            for (i in 0 until 24) {
                val ok = slowProxy.enqueueCacheWrite(
                    itemId = "93715",
                    mediaSourceId = "ms1",
                    offset = i.toLong() * chunk.size,
                    data = chunk,
                    len = chunk.size,
                    etag = "e1",
                    lastMod = null,
                    totalLength = totalLength,
                    contentType = "video/mp4",
                )
                if (ok) accepted++ else dropped++
            }
            val elapsedMs = System.currentTimeMillis() - t0
            assertTrue("enqueue 24MB must not block (took ${elapsedMs}ms)", elapsedMs < 1_000L)
            assertTrue("must drop chunks beyond 16MB cap (dropped=$dropped)", dropped >= 6)
            assertTrue("accepted chunks must be <= 17 (accepted=$accepted)", accepted <= 17)
            assertTrue(
                "queued bytes must stay <= 16MB (was ${slowProxy.queuedWriteBytesCount})",
                slowProxy.queuedWriteBytesCount <= LocalStreamProxy.DEFAULT_MAX_WRITE_QUEUE_BYTES,
            )
            assertTrue("dropped counter must record drops", slowProxy.droppedWriteChunksCount >= 6L)
        } finally {
            slowProxy.stop()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun playbackKeepsMatchingHeadAndReusesPartialCacheWithoutDuplicateReads() {
        val dir = Files.createTempDirectory("lg-head-handoff").toFile()
        val cache = ShortTermRangeCache(dir)
        val local = LocalStreamProxy(baseClient = client, shortTermRangeCache = cache)
        try {
            val url = upstream.url("/v").toString()
            cache.putBytes("film", "src", 0L, "ABC".toByteArray(), 9L)
            upstream.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 3-8/9").setBody("DEFGHI")
                .setHeadersDelay(250, TimeUnit.MILLISECONDS))
            assertTrue(local.prefetchHeadBytes("film", url, "src", 9L))
            assertEquals("bytes=3-8", upstream.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("Range"))
            local.prepareForPlayback("film", "src", url)
            val player = local.registerStream("film", url, "src")
            client.newCall(Request.Builder().url(player).header("Range", "bytes=1-8").build()).execute().use {
                assertEquals(206, it.code)
                assertEquals("BCDEFGHI", it.body!!.string())
            }
            assertEquals(1, upstream.requestCount)
        } finally {
            local.stop()
            dir.deleteRecursively()
        }
    }

    @Test
    fun playbackDropsDifferentUrlEvenWithMatchingItemAndSource() {
        val dir = Files.createTempDirectory("lg-head-switch").toFile()
        val local = LocalStreamProxy(baseClient = client, shortTermRangeCache = ShortTermRangeCache(dir))
        try {
            upstream.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-2/3").setBody("old")
                .setHeadersDelay(500, TimeUnit.MILLISECONDS))
            upstream.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-2/3").setBody("new"))
            assertTrue(local.prefetchHeadBytes("film", upstream.url("/old").toString(), "src", 3L))
            assertEquals("/old", upstream.takeRequest(2, TimeUnit.SECONDS)!!.path)
            val url = upstream.url("/new").toString()
            local.prepareForPlayback("film", "src", url)
            val player = local.registerStream("film", url, "src")
            client.newCall(Request.Builder().url(player).header("Range", "bytes=0-2").build()).execute().use {
                assertEquals("new", it.body!!.string())
            }
            assertEquals("/new", upstream.takeRequest(2, TimeUnit.SECONDS)!!.path)
        } finally {
            local.stop()
            dir.deleteRecursively()
        }
    }

    @Test
    fun realPlaybackJoinsInFlightPrerollWithoutDuplicateUpstreamRequest() {
        val tempDir: File = Files.createTempDirectory("lg-inflight-join-test").toFile()
        val shortTerm = ShortTermRangeCache(tempDir)
        val joinedProxy = LocalStreamProxy(
            baseClient = client,
            maxConcurrentRequests = 6,
            shortTermRangeCache = shortTerm,
        )
        try {
            val totalLen = 256 * 1024 // 256KB
            val fullPayload = ByteArray(totalLen) { (it % 251).toByte() }
            upstream.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val range = request.getHeader("Range") ?: "bytes=0-${totalLen - 1}"
                    val spec = range.removePrefix("bytes=")
                    val start = spec.substringBefore('-').toInt()
                    val endStr = spec.substringAfter('-')
                    val end = if (endStr.isEmpty()) totalLen - 1 else endStr.toInt()
                    val slice = fullPayload.copyOfRange(start, end + 1)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes $start-$end/$totalLen")
                        .addHeader("Content-Type", "video/mp4")
                        .addHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(slice))
                        .throttleBody(32L * 1024L, 100, TimeUnit.MILLISECONDS)
                }
            }

            // 1. Preroll starts downloading bytes=65536-196607 slowly
            val prerollUrl = joinedProxy.registerStream(
                itemId = "92251",
                upstreamUrl = upstream.url("/video.mp4").toString(),
                mediaSourceId = "ms1",
                isPreroll = true,
            )
            var prerollBytes: ByteArray? = null
            val prerollThread = Thread {
                val req = Request.Builder().url(prerollUrl).header("Range", "bytes=65536-196607").build()
                client.newCall(req).execute().use { resp ->
                    prerollBytes = resp.body?.bytes()
                }
            }
            prerollThread.start()

            // Give preroll ~150ms to start streaming from upstream
            Thread.sleep(150)

            // 2. Real playback requests the SAME range while preroll is still in-flight
            joinedProxy.prepareForPlayback("92251", "ms1", upstream.url("/video.mp4").toString())
            val realUrl = joinedProxy.registerStream(
                itemId = "92251",
                upstreamUrl = upstream.url("/video.mp4").toString(),
                mediaSourceId = "ms1",
                isPreroll = false,
            )
            val realReq = Request.Builder().url(realUrl).header("Range", "bytes=65536-196607").build()
            val realBytes = client.newCall(realReq).execute().use { resp ->
                assertEquals(206, resp.code)
                resp.body!!.bytes()
            }
            prerollThread.join(5_000)

            assertEquals(131_072, realBytes.size)
            assertEquals(fullPayload[65536], realBytes[0])
            assertEquals(fullPayload[196607], realBytes.last())
            assertEquals(131_072, prerollBytes?.size)

            // Upstream must only have been hit ONCE (coalesced in-flight, no duplicate download!)
            assertEquals("upstream must be requested only once via in-flight join", 1, upstream.requestCount)

            val stats = joinedProxy.getConnectionStats("92251")
            assertTrue("real playback must count joined bytes as short-term hit", stats.shortTermHitBytes >= 131_072L)
            assertEquals(0L, stats.networkBytes)
        } finally {
            joinedProxy.stop()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun caches302DirectUrlAndInvalidatesOn410() {
        val payload = ByteArray(4096) { (it % 241).toByte() }
        val cdn = MockWebServer()
        cdn.start()
        val originHits = java.util.concurrent.atomic.AtomicInteger(0)
        val cdnHits = java.util.concurrent.atomic.AtomicInteger(0)
        val failFirstTokenWith410 = java.util.concurrent.atomic.AtomicBoolean(false)

        try {
            cdn.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    cdnHits.incrementAndGet()
                    if (request.path == "/direct-v1.mkv" && failFirstTokenWith410.get()) {
                        return MockResponse().setResponseCode(410)
                    }
                    val range = request.getHeader("Range") ?: "bytes=0-4095"
                    val spec = range.removePrefix("bytes=")
                    val start = spec.substringBefore('-').toInt()
                    val endStr = spec.substringAfter('-')
                    val end = if (endStr.isEmpty()) payload.lastIndex else endStr.toInt()
                    val slice = payload.copyOfRange(start, end + 1)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes $start-$end/${payload.size}")
                        .addHeader("Content-Type", "video/x-matroska")
                        .addHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(slice))
                }
            }
            upstream.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val count = originHits.incrementAndGet()
                    val target = if (count == 1) "/direct-v1.mkv" else "/direct-v2.mkv"
                    return MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", cdn.url(target).toString())
                }
            }

            val proxyUrl = proxy.registerStream("third_1", upstream.url("/Videos/1/stream").toString(), mediaSourceId = "ms1")

            // 1st request: hits origin (302) -> cdn (/direct-v1.mkv)
            client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-1023").build()).execute().use { resp ->
                assertEquals(206, resp.code)
                val body = resp.body!!.bytes()
                assertEquals(1024, body.size)
                assertEquals(payload[0], body[0])
            }
            assertEquals("first request hits origin once", 1, originHits.get())
            assertEquals("first request hits cdn once", 1, cdnHits.get())

            // 2nd request (Seek): MUST bypass origin and hit cached CDN direct URL directly
            client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=2048-3071").build()).execute().use { resp ->
                assertEquals(206, resp.code)
                val body = resp.body!!.bytes()
                assertEquals(1024, body.size)
                assertEquals(payload[2048], body[0])
            }
            assertEquals("second range must skip origin 302", 1, originHits.get())
            assertEquals("second range hits cdn directly", 2, cdnHits.get())

            // 3rd request: CDN rejects old direct-v1 with 410 -> proxy invalidates cache, falls back to origin for direct-v2
            failFirstTokenWith410.set(true)
            client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=3072-4095").build()).execute().use { resp ->
                assertEquals(206, resp.code)
                val body = resp.body!!.bytes()
                assertEquals(1024, body.size)
                assertEquals(payload[3072], body[0])
                assertEquals(payload[4095], body.last())
            }
            assertEquals("origin re-queried once after 410 expiry", 2, originHits.get())
        } finally {
            cdn.shutdown()
        }
    }

    @Test
    fun servesHeadLocallyFromKnownMetaWithoutHittingUpstream() {
        val payload = ByteArray(2048) { (it % 199).toByte() }
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Range", "bytes 0-511/${payload.size}")
                    .addHeader("Content-Type", "video/mp4")
                    .addHeader("Accept-Ranges", "bytes")
                    .setBody(Buffer().write(payload.copyOfRange(0, 512)))
            }
        }

        val proxyUrl = proxy.registerStream("head_1", upstream.url("/video.mp4").toString(), mediaSourceId = "ms_head")
        // Initial GET populates knownStreamMeta
        client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-511").build()).execute().use { resp ->
            assertEquals(206, resp.code)
            resp.body!!.bytes()
        }
        assertEquals(1, upstream.requestCount)

        // Subsequent HEAD must be served locally at 0ms without touching upstream
        client.newCall(Request.Builder().url(proxyUrl).head().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("2048", resp.header("Content-Length"))
            assertEquals("video/mp4", resp.header("Content-Type"))
            assertEquals("bytes", resp.header("Accept-Ranges"))
        }
        assertEquals("HEAD must not hit upstream when metadata is known", 1, upstream.requestCount)
    }

    @Test
    fun partialHitServesPrefixImmediatelyBeforeSlowUpstreamResponds() {
        val tempDir = Files.createTempDirectory("short_term_partial_fast").toFile()
        val shortTerm = ShortTermRangeCache(tempDir)
        val fastProxy = LocalStreamProxy(client, maxConcurrentRequests = 4, shortTermRangeCache = shortTerm)
        try {
            val totalLen = 65_536
            val fullPayload = ByteArray(totalLen) { (it % 251).toByte() }
            // Pre-populate first 32KB in short-term cache
            shortTerm.putBytes(
                itemId = "partial_1",
                mediaSourceId = "ms_p",
                streamStart = 0L,
                data = fullPayload.copyOfRange(0, 32_768),
                totalLength = totalLen.toLong(),
                etag = "\"e1\"",
                lastModified = null,
                contentType = "video/mp4",
            )

            upstream.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    Thread.sleep(400)
                    val slice = fullPayload.copyOfRange(32_768, totalLen)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes 32768-${totalLen - 1}/$totalLen")
                        .addHeader("Content-Type", "video/mp4")
                        .addHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(slice))
                }
            }

            val proxyUrl = fastProxy.registerStream("partial_1", upstream.url("/video.mp4").toString(), mediaSourceId = "ms_p")
            val startMs = System.currentTimeMillis()
            client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-65535").build()).execute().use { resp ->
                val headerElapsedMs = System.currentTimeMillis() - startMs
                assertEquals(206, resp.code)
                assertTrue("headers must arrive immediately before 400ms upstream delay, got ${headerElapsedMs}ms", headerElapsedMs < 250L)
                val body = resp.body!!.bytes()
                assertEquals(totalLen, body.size)
                assertEquals(fullPayload[0], body[0])
                assertEquals(fullPayload[32_768], body[32_768])
                assertEquals(fullPayload.last(), body.last())
            }
        } finally {
            fastProxy.stop()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun resumesMidstreamTruncatedBodyTransparently() {
        val totalLen = 8192
        val fullPayload = ByteArray(totalLen) { (it % 239).toByte() }
        val upstreamReqCount = java.util.concurrent.atomic.AtomicInteger(0)

        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val n = upstreamReqCount.incrementAndGet()
                val range = request.getHeader("Range") ?: "bytes=0-8191"
                val spec = range.removePrefix("bytes=")
                val start = spec.substringBefore('-').toInt()
                val endStr = spec.substringAfter('-')
                val end = if (endStr.isEmpty()) totalLen - 1 else endStr.toInt()
                if (n == 1 && start == 0) {
                    // Simulate mid-stream upstream TCP drop halfway through an 8192-byte response
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes 0-${totalLen - 1}/$totalLen")
                        .addHeader("Content-Type", "video/mp4")
                        .setBody(Buffer().write(fullPayload))
                        .setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                }
                val slice = fullPayload.copyOfRange(start, end + 1)
                return MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Range", "bytes $start-$end/$totalLen")
                    .addHeader("Content-Type", "video/mp4")
                    .setBody(Buffer().write(slice))
            }
        }

        val proxyUrl = proxy.registerStream("resume_mid_1", upstream.url("/mid.mp4").toString(), mediaSourceId = "ms_mid")
        client.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-8191").build()).execute().use { resp ->
            assertEquals(206, resp.code)
            val body = resp.body!!.bytes()
            assertEquals("client must receive complete 8192 bytes despite mid-stream drop", totalLen, body.size)
            assertEquals(fullPayload[0], body[0])
            assertEquals(fullPayload[2999], body[2999])
            assertEquals(fullPayload[3000], body[3000])
            assertEquals(fullPayload.last(), body.last())
        }
        assertEquals("upstream called twice (initial + mid-stream resume)", 2, upstreamReqCount.get())
    }
}
