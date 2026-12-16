package com.liuguang.player.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ShortTermRangeCacheTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("short_term_range_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun fullHitPartialHitAndExpiryWorkCorrectly() {
        var fakeNow = 10_000L
        val cache = ShortTermRangeCache(
            rootDir = tempDir,
            maxItems = 2,
            maxBytesPerItem = 1024L * 1024L,
            ttlMs = 600_000L, // 10 min
            clockMs = { fakeNow },
        )

        val payload = ByteArray(4096) { (it % 251).toByte() }
        // Store arbitrary middle range [200_000, 204_096) (e.g. resume preroll range)
        assertTrue(cache.putBytes("92251", "ms1", 200_000L, payload, totalLength = 1_000_000L, etag = "e1", contentType = "video/x-matroska"))

        // 1. Full hit inside stored range
        val full = cache.planRead("92251", "ms1", 200_500L, 202_499L)
        assertTrue(full is ShortTermReadPlan.FullHit)
        full as ShortTermReadPlan.FullHit
        assertEquals(2000L, full.slices.sumOf { it.length })

        // 2. Partial hit extending past stored range
        val partial = cache.planRead("92251", "ms1", 202_000L, 210_000L)
        assertTrue(partial is ShortTermReadPlan.PartialHit)
        partial as ShortTermReadPlan.PartialHit
        assertEquals(2096L, partial.prefixSlices.sumOf { it.length })
        assertEquals(204_096L, partial.upstreamStart)
        assertEquals(210_000L, partial.upstreamEndInclusive)

        // 3. Past 10 min TTL -> expired Miss
        fakeNow += 600_001L
        val expired = cache.planRead("92251", "ms1", 200_500L, 202_499L)
        assertTrue(expired is ShortTermReadPlan.Miss)
    }

    @Test
    fun enforcesMaxTwoItemsAndPerItemCap() {
        var fakeNow = 1_000L
        val cache = ShortTermRangeCache(
            rootDir = tempDir,
            maxItems = 2,
            maxBytesPerItem = 4096L,
            ttlMs = 600_000L,
            clockMs = {
                fakeNow += 100L
                fakeNow
            },
        )
        val chunk = ByteArray(2048) { 0x33 }
        cache.putBytes("item1", "ms1", 0L, chunk, 100_000L)
        cache.putBytes("item2", "ms2", 0L, chunk, 100_000L)
        cache.putBytes("item3", "ms3", 0L, chunk, 100_000L)

        // Max 2 items -> item1 (oldest) evicted, item2 & item3 kept
        assertEquals(2, cache.itemCount())
        assertTrue(cache.planRead("item1", "ms1", 0L, 100L) is ShortTermReadPlan.Miss)
        assertTrue(cache.planRead("item2", "ms2", 0L, 100L) is ShortTermReadPlan.FullHit)
        assertTrue(cache.planRead("item3", "ms3", 0L, 100L) is ShortTermReadPlan.FullHit)

        // Per-item cap (4096 bytes): adding 3x 2048B segments to item3 keeps total <= 4096B
        cache.putBytes("item3", "ms3", 10_000L, chunk, 100_000L)
        cache.putBytes("item3", "ms3", 20_000L, chunk, 100_000L)
        assertTrue(cache.planRead("item3", "ms3", 20_000L, 21_000L) is ShortTermReadPlan.FullHit)
        assertTrue(cache.totalSizeBytes() <= 4096L + 2048L)
    }
}
