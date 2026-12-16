package com.liuguang.player.player

import com.liuguang.player.data.MediaSource
import com.liuguang.player.data.PlaybackInfoResponse
import com.liuguang.player.data.PlaybackReportRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class PlaybackStarterTest {
    @Test
    fun reusesPrefetchWithinNinetySecondsAndRefetchesAfterExpiry() = runBlocking {
        val apiCalls = AtomicInteger(0)
        var fakeNow = 1_000_000L

        val gateway = object : PlaybackApiGateway {
            override suspend fun getPlaybackInfo(userId: String, itemId: String): PlaybackInfoResponse {
                val n = apiCalls.incrementAndGet()
                return PlaybackInfoResponse(
                    mediaSources = listOf(MediaSource(id = "fresh_$n")),
                    playSessionId = "ps_fresh_$n",
                )
            }

            override suspend fun reportPlayingStart(report: PlaybackReportRequest) = Unit
        }

        val prefetched = PrefetchedPlaybackEntry(
            itemId = "91616",
            userId = "u1",
            info = PlaybackInfoResponse(
                mediaSources = listOf(MediaSource(id = "prefetched_1")),
                playSessionId = "ps_prefetched_1",
            ),
            fetchedAtMs = fakeNow - 60_000L, // 60s old -> fresh
        )

        val starter = PlaybackStarter(gateway, clockMs = { fakeNow })

        // Within 90s -> reuse prefetch without calling gateway
        val r1 = starter.resolvePlaybackInfo("u1", "91616", prefetched)
        assertTrue(r1.fromPrefetch)
        assertEquals("ps_prefetched_1", r1.info.playSessionId)
        assertEquals(0, apiCalls.get())

        // Advance past 90s (91s old) -> must re-fetch from gateway
        fakeNow += 31_000L
        val r2 = starter.resolvePlaybackInfo("u1", "91616", prefetched)
        assertFalse(r2.fromPrefetch)
        assertEquals("ps_fresh_1", r2.info.playSessionId)
        assertEquals(1, apiCalls.get())
    }

    @Test
    fun playingReportFailureDoesNotBlockOrBreakStartup() = runBlocking(Dispatchers.Default) {
        val errorCaptured = CompletableDeferred<Throwable>()
        val gateway = object : PlaybackApiGateway {
            override suspend fun getPlaybackInfo(userId: String, itemId: String): PlaybackInfoResponse =
                PlaybackInfoResponse(
                    mediaSources = listOf(MediaSource(id = "ms_1")),
                    playSessionId = "ps_1",
                )

            override suspend fun reportPlayingStart(report: PlaybackReportRequest) {
                delay(200)
                throw IOException("simulated report failure")
            }
        }

        val starter = PlaybackStarter(gateway)
        val t0 = System.currentTimeMillis()
        starter.reportStartNonBlocking(
            reportScope = this,
            report = PlaybackReportRequest(
                itemId = "91616",
                mediaSourceId = "ms_1",
                playSessionId = "ps_1",
                positionTicks = 0L,
            ),
            onError = { err -> errorCaptured.complete(err) },
        )
        val elapsedReturn = System.currentTimeMillis() - t0
        assertTrue("reportStartNonBlocking should return immediately (<100ms), was ${elapsedReturn}ms", elapsedReturn < 100L)

        val err = errorCaptured.await()
        assertTrue(err is IOException)
    }

    @Test
    fun invalidatesPrefetchIfAnyOtherPlaybackStartedAfterPrefetch() = runBlocking {
        val apiCalls = AtomicInteger(0)
        val fakeNow = 2_000_000L
        val gateway = object : PlaybackApiGateway {
            override suspend fun getPlaybackInfo(userId: String, itemId: String): PlaybackInfoResponse {
                val n = apiCalls.incrementAndGet()
                return PlaybackInfoResponse(
                    mediaSources = listOf(MediaSource(id = "fresh_$n")),
                    playSessionId = "ps_fresh_$n",
                )
            }

            override suspend fun reportPlayingStart(report: PlaybackReportRequest) = Unit
        }
        val starter = PlaybackStarter(gateway, clockMs = { fakeNow })

        // Prefetched at generation 3 (only 5s ago, well within 90s TTL)
        val prefetched = PrefetchedPlaybackEntry(
            itemId = "92126",
            userId = "u1",
            info = PlaybackInfoResponse(
                mediaSources = listOf(MediaSource(id = "ms_old")),
                playSessionId = "ps_old",
            ),
            fetchedAtMs = fakeNow - 5_000L,
            fetchedGeneration = 3L,
        )

        // Still at generation 3 (no playback started since prefetch) -> reuse allowed
        val rReuse = starter.resolvePlaybackInfo("u1", "92126", prefetched, currentPlaybackGeneration = 3L)
        assertTrue(rReuse.fromPrefetch)
        assertEquals("ps_old", rReuse.info.playSessionId)
        assertEquals(0, apiCalls.get())

        // Another item was played -> generation advanced to 4 -> must invalidate and refetch!
        val rRefetch = starter.resolvePlaybackInfo("u1", "92126", prefetched, currentPlaybackGeneration = 4L)
        assertFalse(rRefetch.fromPrefetch)
        assertEquals("ps_fresh_1", rRefetch.info.playSessionId)
        assertEquals(1, apiCalls.get())
    }

    @Test
    fun resumeDisablesInitialReadaheadAnd403RetriesExactlyOnce() {
        assertEquals("0", PlaybackReadaheadPolicy.initialReadaheadSecs(120.0))
        assertEquals("0", PlaybackReadaheadPolicy.initialReadaheadSecs(0.5))
        assertEquals("30", PlaybackReadaheadPolicy.initialReadaheadSecs(0.0))

        assertTrue(Http403RetryPolicy.shouldRetryAfterEndFileError(403, alreadyRetried = false))
        assertFalse(Http403RetryPolicy.shouldRetryAfterEndFileError(403, alreadyRetried = true))
        assertFalse(Http403RetryPolicy.shouldRetryAfterEndFileError(404, alreadyRetried = false))
        assertFalse(Http403RetryPolicy.shouldRetryAfterEndFileError(null, alreadyRetried = false))
    }
}
